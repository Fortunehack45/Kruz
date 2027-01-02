package com.kruz.app

import com.kruz.app.model.assemblePulseThreads
import com.kruz.app.model.findPulseOrThreadChild
import com.kruz.app.model.findThreadRootForPost
import com.kruz.app.model.removePulseOrThreadChild
import com.kruz.app.model.updatePulseOrThreadChild
import com.kruz.app.ui.components.KruzChromeTouchShield
import com.kruz.app.ui.components.KruzOverlayContainer
import com.kruz.app.ui.components.kruzFrostedStatusBar
import com.kruz.app.ui.components.kruzFrostedSurface
import com.kruz.app.ui.components.kruzGlassEdgeColor
import androidx.compose.ui.unit.IntOffset
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import kotlin.math.roundToInt

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.kruz.app.data.KruzFastCache
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.model.*
import com.kruz.app.ui.components.*
import com.kruz.app.ui.screens.*
import com.kruz.app.ui.theme.DesignTokens
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import com.kruz.app.ui.theme.KruzFontFamily
import com.kruz.app.ui.theme.KruzThemeMode
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal fun buildNotificationLaunchUri(
    dataUri: Uri? = null,
    action: String? = null,
    callId: String = "",
    convId: String = "",
    postId: String = "",
    commentId: String = "",
    postKind: String = "",
    commSlug: String = "",
    actorHandle: String = "",
    targetTab: String = "",
    kind: String = "",
    txType: String = "",
    recipientUserId: String = "",
    recipientHandle: String = "",
    draftId: String = "",
    draftKind: String = "",
    gameSessionId: String = "",
): Uri? {
    fun appendAcct(uri: Uri): Uri {
        val cleanUid = recipientUserId.trim()
        val cleanHandle = recipientHandle.trim().removePrefix("@")
        if (cleanUid.isBlank()) return uri
        val existingAcct = uri.getQueryParameter("acct")
        if (!existingAcct.isNullOrBlank()) return uri
        val b = uri.buildUpon().appendQueryParameter("acct", cleanUid)
        if (cleanHandle.isNotBlank() && uri.getQueryParameter("acct_handle").isNullOrBlank()) {
            b.appendQueryParameter("acct_handle", cleanHandle)
        }
        return b.build()
    }

    if (callId.isNotBlank()) {
        val b = Uri.parse("kruz://shortcut/call/${Uri.encode(callId)}").buildUpon()
        if (action == com.kruz.app.push.KruzNotificationHelper.ACTION_CALL_ACCEPT) {
            b.appendQueryParameter("accept", "1")
        }
        return appendAcct(b.build())
    }
    val lowerKindEarly = kind.trim().lowercase()
    val lowerTabEarly = targetTab.trim().lowercase()
    if (lowerKindEarly == "game" || lowerTabEarly == "games") {
        val cleanGameId = gameSessionId.trim()
        val gameUri = if (cleanGameId.isNotBlank()) {
            Uri.parse("kruz://shortcut/game/${Uri.encode(cleanGameId)}")
        } else {
            Uri.parse("kruz://shortcut/games")
        }
        return appendAcct(gameUri)
    }
    if (lowerKindEarly == "missed_call") {
        return appendAcct(Uri.parse("kruz://shortcut/calls"))
    }
    if (lowerKindEarly == "draft_reminder" || draftId.isNotBlank()) {
        val cleanDraftId = draftId.trim()
        val b = Uri.parse("kruz://shortcut/draft/${Uri.encode(cleanDraftId)}").buildUpon()
        if (draftKind.isNotBlank()) b.appendQueryParameter("kind", draftKind.trim().lowercase())
        return appendAcct(b.build())
    }
    if (dataUri != null) {
        return appendAcct(dataUri)
    }
    if (convId.isNotBlank()) {
        return appendAcct(Uri.parse("kruz://shortcut/chat/${Uri.encode(convId)}"))
    }
    if (postId.isNotBlank()) {
        val b = Uri.parse("kruz://post/${Uri.encode(postId)}").buildUpon()
        val cleanKind = postKind.trim().lowercase()
        if (cleanKind.isNotBlank()) b.appendQueryParameter("post_kind", cleanKind)
        val cleanComment = commentId.trim()
        if (cleanComment.isNotBlank()) b.appendQueryParameter("comment_id", cleanComment)
        val cleanSlug = commSlug.trim()
        if (cleanSlug.isNotBlank()) b.appendQueryParameter("community_slug", cleanSlug)
        return appendAcct(b.build())
    }
    if (commSlug.isNotBlank()) {
        return appendAcct(Uri.parse("kruz://k/${Uri.encode(commSlug.removePrefix("k/"))}"))
    }
    val lowerKind = kind.trim().lowercase()
    val lowerTab = targetTab.trim().lowercase()
    val lowerTx = txType.trim().lowercase()
    if (lowerKind == "achievement") {
        val cleanRecHandle = recipientHandle.trim().removePrefix("@")
        val achUri = if (cleanRecHandle.isNotBlank()) {
            Uri.parse("kruz://u/${Uri.encode(cleanRecHandle)}/achievements")
        } else {
            Uri.parse("kruz://shortcut/notifications")
        }
        return appendAcct(achUri)
    }
    if (actorHandle.isNotBlank()) {
        return appendAcct(Uri.parse("kruz://u/${Uri.encode(actorHandle.removePrefix("@"))}"))
    }
    val route = when {
        lowerTab == "premium" || (lowerKind == "subscribe" && lowerTx == "org_verification") -> "premium"
        lowerTab == "chat" || lowerKind in setOf("message", "message_reaction", "pinned_message", "group_join") -> "chat"
        lowerTab == "calls" || lowerKind == "call" || lowerKind == "missed_call" -> "calls"
        lowerTab == "games" || lowerKind == "game" -> "games"
        lowerTab == "vibe" || lowerKind == "vibe" -> "vibe"
        lowerTab == "reels" -> "reels"
        lowerTab == "squads" -> "squads"
        lowerKind == "kz_reward" -> "wallet?section=kz"
        lowerTab == "wallet" || lowerKind in setOf("tip", "transfer", "subscribe", "withdrawal", "market_trade") -> "wallet"
        lowerTab.isNotBlank() || lowerKind.isNotBlank() -> "notifications"
        else -> ""
    }
    return if (route.isNotBlank()) appendAcct(Uri.parse("kruz://shortcut/$route")) else null
}

class MainActivity : ComponentActivity() {
    private val deepLinkUriState = mutableStateOf<Uri?>(null)
    private val deepLinkNonceState = mutableIntStateOf(0)
    private val pipHostState = com.kruz.app.media.KruzPipHostState()
    private var pipReceiverRegistered = false

    private val pipActionReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: Intent?) {
            if (intent?.action == com.kruz.app.media.ACTION_KRUZ_PIP_TOGGLE_PLAY) {
                pipHostState.activeVideo?.onTogglePlayPause?.invoke()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pipHostState.onRequestEnterPip = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && pipHostState.activeVideo != null) {
                com.kruz.app.media.buildKruzPipParams(this, pipHostState.activeVideo)?.let { params ->
                    runCatching { enterPictureInPictureMode(params) }
                }
            }
        }
        runCatching {
            ContextCompat.registerReceiver(
                this,
                pipActionReceiver,
                android.content.IntentFilter(com.kruz.app.media.ACTION_KRUZ_PIP_TOGGLE_PLAY),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            pipReceiverRegistered = true
        }
        val appCtxForShortcuts = applicationContext
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            com.kruz.app.util.KruzShortcutsHelper.syncDynamicShortcuts(appCtxForShortcuts, onlyIfEmpty = true)
        }
        KruzSupabaseClient.restoreSession(this)
        val launchUri = resolveLaunchUri(intent)
        val targetAcctUid = launchUri?.getQueryParameter("acct")?.trim().orEmpty()
        var coldSwitchedHandle: String? = null
        if (targetAcctUid.isNotBlank() && targetAcctUid != KruzSupabaseClient.currentUserId) {
            val savedTarget = KruzSupabaseClient.listSavedAccounts(this).firstOrNull { it.userId == targetAcctUid }
            if (savedTarget != null && KruzSupabaseClient.switchAccount(this, targetAcctUid)) {
                coldSwitchedHandle = savedTarget.handle
            }
        }
        deepLinkUriState.value = launchUri
        if (launchUri != null) deepLinkNonceState.intValue += 1
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
            navigationBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
        )
        // Adaptive 60-120Hz display mode selection matching the current screen resolution
        runCatching {
            val disp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else @Suppress("DEPRECATION") windowManager.defaultDisplay
            val cur = disp?.mode
            val best = disp?.supportedModes
                ?.filter { cur == null || (it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight) }
                ?.maxByOrNull { it.refreshRate }
            if (best != null && (cur == null || best.modeId != cur.modeId)) {
                window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
            }
        }
        setContent {
            KruzAppRoot(
                initialDeepLinkUri = deepLinkUriState.value,
                deepLinkNonce = deepLinkNonceState.intValue,
                initialAutoSwitchedHandle = coldSwitchedHandle,
                pipHostState = pipHostState,
            )
        }
    }

    override fun onStart() {
        super.onStart()
        com.kruz.app.ui.components.KruzAppMediaLifecycle.onForeground()
    }

    override fun onStop() {
        super.onStop()
        val pm = getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager
        val screenInteractive = pm?.isInteractive ?: true
        val keepFloatingPlaying = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && isInPictureInPictureMode && screenInteractive
        if (!isChangingConfigurations && !keepFloatingPlaying) {
            com.kruz.app.ui.components.KruzAppMediaLifecycle.onBackground(this)
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !isInPictureInPictureMode && pipHostState.activeVideo?.isPlaying == true) {
            com.kruz.app.media.buildKruzPipParams(this, pipHostState.activeVideo)?.let { params ->
                runCatching { enterPictureInPictureMode(params) }
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: android.content.res.Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pipHostState.isInPipMode = isInPictureInPictureMode
        if (!isInPictureInPictureMode && !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
            com.kruz.app.ui.components.KruzAppMediaLifecycle.onBackground(this)
        }
    }

    override fun onPictureInPictureUiStateChanged(pipState: android.app.PictureInPictureUiState) {
        super.onPictureInPictureUiStateChanged(pipState)
        if (Build.VERSION.SDK_INT >= 35) {
            pipHostState.isInPipMode = pipState.isTransitioningToPip || isInPictureInPictureMode
        }
    }

    override fun onDestroy() {
        if (pipReceiverRegistered) {
            runCatching { unregisterReceiver(pipActionReceiver) }
            pipReceiverRegistered = false
        }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val launchUri = resolveLaunchUri(intent)
        deepLinkUriState.value = launchUri
        if (launchUri != null) deepLinkNonceState.intValue += 1
    }

    private fun resolveLaunchUri(intent: Intent?): Uri? {
        if (intent == null) return null
        val extras = intent.extras
        fun firstExtra(vararg keys: String): String {
            if (extras == null) return ""
            for (k in keys) {
                val v = extras.getString(k)?.trim()
                if (!v.isNullOrBlank()) return v
            }
            return ""
        }
        return buildNotificationLaunchUri(
            dataUri = intent.data,
            action = intent.action,
            callId = firstExtra(com.kruz.app.push.KruzNotificationHelper.EXTRA_CALL_ID, "call_id"),
            convId = firstExtra(com.kruz.app.push.KruzNotificationHelper.EXTRA_TARGET_CONV_ID, "target_conversation_id", "conversation_id"),
            postId = firstExtra(com.kruz.app.push.KruzNotificationHelper.EXTRA_TARGET_POST_ID, "target_post_id", "post_id"),
            commentId = firstExtra(com.kruz.app.push.KruzNotificationHelper.EXTRA_TARGET_COMMENT_ID, "target_comment_id", "comment_id"),
            postKind = firstExtra(com.kruz.app.push.KruzNotificationHelper.EXTRA_POST_KIND, "post_kind"),
            commSlug = firstExtra(com.kruz.app.push.KruzNotificationHelper.EXTRA_TARGET_COMMUNITY_SLUG, "target_community_slug", "community_slug"),
            actorHandle = firstExtra(com.kruz.app.push.KruzNotificationHelper.EXTRA_ACTOR_HANDLE, "visitor_handle", "follower_handle"),
            targetTab = firstExtra(com.kruz.app.push.KruzNotificationHelper.EXTRA_TARGET_TAB, "target_tab"),
            kind = firstExtra(com.kruz.app.push.KruzNotificationHelper.EXTRA_NOTIF_KIND, "kind"),
            txType = firstExtra(com.kruz.app.push.KruzNotificationHelper.EXTRA_TX_TYPE, "tx_type"),
            recipientUserId = firstExtra(com.kruz.app.push.KruzNotificationHelper.EXTRA_RECIPIENT_USER_ID, "recipient_user_id", "user_id"),
            recipientHandle = firstExtra(com.kruz.app.push.KruzNotificationHelper.EXTRA_RECIPIENT_HANDLE, "recipient_handle"),
            draftId = firstExtra(com.kruz.app.push.KruzNotificationHelper.EXTRA_DRAFT_ID, "draft_id", "target_draft_id"),
            draftKind = firstExtra(com.kruz.app.push.KruzNotificationHelper.EXTRA_DRAFT_KIND, "draft_kind"),
            gameSessionId = firstExtra(com.kruz.app.push.KruzNotificationHelper.EXTRA_GAME_SESSION_ID, "game_session_id", "session_id"),
        )
    }
}

private object KruzNoIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = object : Modifier.Node() {}
    override fun hashCode(): Int = -1
    override fun equals(other: Any?): Boolean = other === this
}

private data class HydrationWave1(
    val profJson: org.json.JSONArray,
    val txJson: org.json.JSONArray,
    val callsJson: org.json.JSONArray,
    val mutualsJson: org.json.JSONArray,
    val postsJson: org.json.JSONArray,
    val reelsJson: org.json.JSONArray = org.json.JSONArray(),
    val myEngJson: org.json.JSONArray,
    val svJson: org.json.JSONArray,
    val pvJson: org.json.JSONArray,
    val myCEngJson: org.json.JSONArray,
    val bcJson: org.json.JSONArray,
    val stJson: org.json.JSONArray,
    val myStoryViewsJson: org.json.JSONArray,
    val commJson: org.json.JSONArray,
    val joinedSlugSet: Set<String>,
    val commRoles: Map<String, String>,
    val spacesJson: org.json.JSONArray,
    val spaceReminders: Set<String>,
    val notifsJson: org.json.JSONArray,
    val authEmail: String?,
)

private fun parseSpaceItem(sp: org.json.JSONObject, myReminderIds: Set<String> = emptySet()): SpaceItem {
    val host = sp.optJSONObject("host")
    val hHandle = host?.let { KruzSupabaseClient.optClean(it, "handle") }.orEmpty()
    val hName = host?.let { KruzSupabaseClient.optClean(it, "display_name") } ?: hHandle.ifBlank { "Host" }
    val hTierRaw = (host?.let { KruzSupabaseClient.optClean(it, "account_tier") } ?: "free").lowercase()
    val hShape = (host?.let { KruzSupabaseClient.optClean(it, "avatar_shape") } ?: "circle").lowercase()
    val hIsOrg = hTierRaw.startsWith("org_")
    val hIsGov = hTierRaw == "gov" || hTierRaw == "gov_school"
    val hVerified = hTierRaw != "free" && hTierRaw.isNotBlank()
    val hInit = hName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "H" }
    val hAvatar = host?.let { KruzSupabaseClient.optClean(it, "avatar_url") }
    val rawStatus = (KruzSupabaseClient.optClean(sp, "status") ?: if (sp.optBoolean("is_live", false)) "live" else if (!sp.isNull("ended_at")) "ended" else "scheduled").lowercase()
    val normStatus = when (rawStatus) {
        "scheduled" -> "scheduled"
        "ended" -> "ended"
        else -> "live"
    }
    val sid = sp.optString("id")
    return SpaceItem(
        id = sid,
        title = KruzSupabaseClient.optClean(sp, "title") ?: "Kruz Space",
        campus = KruzSupabaseClient.optClean(sp, "campus") ?: "ALL",
        topic = KruzSupabaseClient.optClean(sp, "topic") ?: "General",
        listeners = sp.optInt("listeners_count", if (normStatus == "live") 1 else 0),
        avatarOneRes = null,
        avatarOneInitials = hInit,
        avatarOneColor = if (hIsOrg) 0xFF1F2430L else 0xFF2E323BL,
        hostId = KruzSupabaseClient.optClean(sp, "host_id") ?: host?.optString("id").orEmpty(),
        hostName = hName,
        hostHandle = hHandle,
        hostAvatarUrl = hAvatar,
        hostIsSquare = hIsOrg && hShape == "square",
        hostVerified = hVerified,
        hostIsGov = hIsGov,
        hostAffiliatedOrg = host?.let { KruzSupabaseClient.optClean(it, "affiliated_org") },
        hostAffiliatedOrgAvatarUrl = host?.let { KruzSupabaseClient.optClean(it, "affiliated_org_avatar_url") },
        status = normStatus,
        scheduledForIso = KruzSupabaseClient.optClean(sp, "scheduled_for"),
        startedAtIso = KruzSupabaseClient.optClean(sp, "started_at"),
        endedAtIso = KruzSupabaseClient.optClean(sp, "ended_at"),
        recordSpace = sp.optBoolean("record_space", false),
        peakListeners = sp.optInt("peak_listeners", maxOf(1, sp.optInt("listeners_count", 0))),
        remindersCount = sp.optInt("reminders_count", 0),
        reminded = sid in myReminderIds,
        postId = KruzSupabaseClient.optClean(sp, "post_id"),
        audioUrl = KruzSupabaseClient.optClean(sp, "audio_url"),
        durationSec = if (sp.has("duration_sec") && !sp.isNull("duration_sec")) sp.optInt("duration_sec") else null,
        speakers = listOf(
            SpaceSpeakerItem(
                name = hName,
                role = "Host",
                initials = hInit,
                colorHex = 0xFF2E323BL,
                avatarUrl = hAvatar,
                isSquare = hIsOrg && hShape == "square",
                speaking = normStatus == "live",
            ),
        ),
    )
}

private fun parseStoryReplyAttachment(obj: org.json.JSONObject?): StoryReplyAttachment? {
    if (obj == null) return null
    val bgStartRaw = KruzSupabaseClient.optClean(obj, "bg_hex_start") ?: KruzSupabaseClient.optClean(obj, "bgHexStart")
    val bgEndRaw = KruzSupabaseClient.optClean(obj, "bg_hex_end") ?: KruzSupabaseClient.optClean(obj, "bgHexEnd")
    fun parseHex(s: String?, fb: Long): Long = if (s.isNullOrBlank()) fb else runCatching {
        if (s.startsWith("#")) android.graphics.Color.parseColor(s).toLong() and 0xFFFFFFFFL else s.toLong()
    }.getOrDefault(fb)
    return StoryReplyAttachment(
        storyId = KruzSupabaseClient.optClean(obj, "story_id") ?: KruzSupabaseClient.optClean(obj, "storyId").orEmpty(),
        authorName = KruzSupabaseClient.optClean(obj, "author_name") ?: KruzSupabaseClient.optClean(obj, "authorName").orEmpty(),
        authorHandle = KruzSupabaseClient.optClean(obj, "author_handle") ?: KruzSupabaseClient.optClean(obj, "authorHandle").orEmpty(),
        slideType = KruzSupabaseClient.optClean(obj, "slide_type") ?: KruzSupabaseClient.optClean(obj, "slideType") ?: "photo",
        mediaUrl = KruzSupabaseClient.optClean(obj, "media_url") ?: KruzSupabaseClient.optClean(obj, "mediaUrl"),
        caption = KruzSupabaseClient.optClean(obj, "caption").orEmpty(),
        textOverlay = KruzSupabaseClient.optClean(obj, "text_overlay") ?: KruzSupabaseClient.optClean(obj, "textOverlay").orEmpty(),
        bgHexStart = parseHex(bgStartRaw, 0xFF141720L),
        bgHexEnd = parseHex(bgEndRaw, 0xFF281816L),
    )
}

private fun storyReplyToJson(sr: StoryReplyAttachment): org.json.JSONObject =
    org.json.JSONObject()
        .put("story_id", sr.storyId)
        .put("author_name", sr.authorName)
        .put("author_handle", sr.authorHandle)
        .put("slide_type", sr.slideType)
        .put("media_url", sr.mediaUrl ?: org.json.JSONObject.NULL)
        .put("caption", sr.caption)
        .put("text_overlay", sr.textOverlay)
        .put("bg_hex_start", String.format("#%06X", sr.bgHexStart and 0xFFFFFF))
        .put("bg_hex_end", String.format("#%06X", sr.bgHexEnd and 0xFFFFFF))

private fun parseChatAttachment(obj: org.json.JSONObject?): ChatAttachment? {
    if (obj == null) return null
    val kind = KruzSupabaseClient.optClean(obj, "kind") ?: return null
    return ChatAttachment(
        kind = kind,
        thumbnailUrl = KruzSupabaseClient.optClean(obj, "thumbnail_url") ?: KruzSupabaseClient.optClean(obj, "thumbnailUrl"),
        durationLabel = KruzSupabaseClient.optClean(obj, "duration_label") ?: KruzSupabaseClient.optClean(obj, "durationLabel"),
        label = KruzSupabaseClient.optClean(obj, "label"),
        address = KruzSupabaseClient.optClean(obj, "address"),
        lat = if (obj.has("lat") && !obj.isNull("lat")) obj.optDouble("lat") else null,
        lng = if (obj.has("lng") && !obj.isNull("lng")) obj.optDouble("lng") else null,
        postId = KruzSupabaseClient.optClean(obj, "post_id") ?: KruzSupabaseClient.optClean(obj, "postId"),
        postKind = KruzSupabaseClient.optClean(obj, "post_kind") ?: KruzSupabaseClient.optClean(obj, "postKind"),
        authorName = KruzSupabaseClient.optClean(obj, "author_name") ?: KruzSupabaseClient.optClean(obj, "authorName"),
        authorHandle = KruzSupabaseClient.optClean(obj, "author_handle") ?: KruzSupabaseClient.optClean(obj, "authorHandle"),
        authorAvatarUrl = KruzSupabaseClient.optClean(obj, "author_avatar_url") ?: KruzSupabaseClient.optClean(obj, "authorAvatarUrl"),
        authorIsSquare = obj.optBoolean("author_is_square", false),
        authorVerified = obj.optBoolean("author_verified", false),
        authorIsGov = obj.optBoolean("author_is_gov", false),
        authorAffiliatedOrg = KruzSupabaseClient.optClean(obj, "author_affiliated_org") ?: KruzSupabaseClient.optClean(obj, "authorAffiliatedOrg"),
        authorAffiliatedOrgAvatarUrl = KruzSupabaseClient.optClean(obj, "author_affiliated_org_avatar_url") ?: KruzSupabaseClient.optClean(obj, "authorAffiliatedOrgAvatarUrl"),
        body = KruzSupabaseClient.optClean(obj, "body"),
        mediaUrl = KruzSupabaseClient.optClean(obj, "media_url") ?: KruzSupabaseClient.optClean(obj, "mediaUrl"),
        isVideo = obj.optBoolean("is_video", false),
        amountKobo = obj.optLong("amount_kobo", obj.optLong("amountKobo", 0L)),
        reference = KruzSupabaseClient.optClean(obj, "reference"),
        note = KruzSupabaseClient.optClean(obj, "note"),
        senderHandle = KruzSupabaseClient.optClean(obj, "sender_handle") ?: KruzSupabaseClient.optClean(obj, "senderHandle"),
        recipientHandle = KruzSupabaseClient.optClean(obj, "recipient_handle") ?: KruzSupabaseClient.optClean(obj, "recipientHandle"),
    )
}

private fun chatAttachmentToJson(att: ChatAttachment): org.json.JSONObject =
    org.json.JSONObject().apply {
        put("kind", att.kind)
        att.thumbnailUrl?.let { put("thumbnail_url", it) }
        att.durationLabel?.let { put("duration_label", it) }
        att.label?.let { put("label", it) }
        att.address?.let { put("address", it) }
        att.lat?.let { put("lat", it) }
        att.lng?.let { put("lng", it) }
        att.postId?.let { put("post_id", it) }
        att.postKind?.let { put("post_kind", it) }
        att.authorName?.let { put("author_name", it) }
        att.authorHandle?.let { put("author_handle", it) }
        att.authorAvatarUrl?.let { put("author_avatar_url", it) }
        put("author_is_square", att.authorIsSquare)
        put("author_verified", att.authorVerified)
        put("author_is_gov", att.authorIsGov)
        att.authorAffiliatedOrg?.takeIf { it.isNotBlank() }?.let { put("author_affiliated_org", it) }
        att.authorAffiliatedOrgAvatarUrl?.takeIf { it.isNotBlank() }?.let { put("author_affiliated_org_avatar_url", it) }
        att.body?.let { put("body", it) }
        att.mediaUrl?.let { put("media_url", it) }
        put("is_video", att.isVideo)
    }

private fun saveDeviceTheme(ctx: android.content.Context, mode: KruzThemeMode) {
    val s = when (mode) {
        KruzThemeMode.OLED -> "oled"
        KruzThemeMode.LIGHT -> "light"
        else -> "dark"
    }
    ctx.getSharedPreferences("kruz_prefs", android.content.Context.MODE_PRIVATE)
        .edit()
        .putString("device_theme_mode", s)
        .apply()
}

private fun loadDeviceTheme(ctx: android.content.Context, fallback: KruzThemeMode): KruzThemeMode {
    val raw = ctx.getSharedPreferences("kruz_prefs", android.content.Context.MODE_PRIVATE)
        .getString("device_theme_mode", null) ?: return fallback
    return when (raw.lowercase()) {
        "oled" -> KruzThemeMode.OLED
        "light" -> KruzThemeMode.LIGHT
        "dark" -> KruzThemeMode.DARK
        else -> fallback
    }
}

private fun isSystemGroupMessage(mediaType: String?, body: String): Boolean {
    if (mediaType.equals("system", ignoreCase = true)) return true
    val trimmed = body.trim()
    return trimmed == "Joined the group." ||
        trimmed == "Joined the group" ||
        trimmed == "Left the group." ||
        trimmed == "Left the group" ||
        trimmed.matches(Regex("^Created group .+\\.?$")) ||
        trimmed.matches(Regex("^.+ joined( the group| using an invite link)\\.?$")) ||
        trimmed.matches(Regex("^.+ left\\.?$"))
}

private fun formatSystemGroupText(body: String, isMine: Boolean): String {
    val clean = body.trim().removeSuffix(".")
    return when {
        isMine && clean == "Joined the group" -> "You joined the group"
        isMine && clean == "Left the group" -> "You left"
        isMine && clean.startsWith("Created group ") -> "You created group ${clean.removePrefix("Created group ")}"
        else -> clean
    }
}

private fun hasSavedDeviceTheme(ctx: android.content.Context): Boolean =
    ctx.getSharedPreferences("kruz_prefs", android.content.Context.MODE_PRIVATE)
        .contains("device_theme_mode")

private fun checkOsNotifEnabled(ctx: android.content.Context): Boolean {
    val mgrEnabled = NotificationManagerCompat.from(ctx).areNotificationsEnabled()
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        mgrEnabled && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    } else {
        mgrEnabled
    }
}

private fun isStoryExpiredIso(expiresIso: String?): Boolean {
    if (expiresIso.isNullOrBlank()) return false
    return runCatching {
        val norm = expiresIso.trim().replace(" ", "T").let { raw ->
            when {
                raw.endsWith("Z", ignoreCase = true) -> raw
                Regex("[+-]\\d{2}:\\d{2}$").containsMatchIn(raw) -> raw
                Regex("[+-]\\d{2}$").containsMatchIn(raw) -> "$raw:00"
                else -> "${raw}Z"
            }
        }
        val instant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            java.time.OffsetDateTime.parse(norm).toInstant().toEpochMilli()
        } else {
            val clean = norm.substringBefore(".").substringBefore("+").substringBefore("Z")
            java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }.parse(clean)?.time ?: Long.MAX_VALUE
        }
        instant <= System.currentTimeMillis()
    }.getOrDefault(false)
}

private fun isFutureIso(iso: String?): Boolean =
    !iso.isNullOrBlank() && !isStoryExpiredIso(iso)

private fun parseIsoToEpochMs(iso: String?): Long {
    if (iso.isNullOrBlank() || iso.equals("null", ignoreCase = true)) return 0L
    return runCatching {
        val trimmed = iso.trim().replace(" ", "T")
        val clean = trimmed.substringBefore(".").substringBefore("+").substringBefore("Z")
            .let { if (it.length >= 19) it.substring(0, 19) else it }
        java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }.parse(clean)?.time ?: 0L
    }.getOrDefault(0L)
}

private fun utcNowIso(): String =
    java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).apply {
        timeZone = java.util.TimeZone.getTimeZone("UTC")
    }.format(java.util.Date())

private fun receiptRank(status: String?): Int = when (status?.lowercase()) {
    "seen" -> 3
    "delivered" -> 2
    else -> 1
}

private fun normalizeReceiptStatus(status: String?): String = when (status?.lowercase()) {
    "seen" -> "seen"
    "delivered" -> "delivered"
    else -> "sent"
}

private fun maxReceiptStatus(a: String?, b: String?): String =
    if (receiptRank(a) >= receiptRank(b)) normalizeReceiptStatus(a) else normalizeReceiptStatus(b)

private fun promoteOutgoingReceipts(messages: List<ChatMessageItem>): List<ChatMessageItem> {
    if (messages.isEmpty()) return messages
    var maxRank = 1
    val out = messages.toMutableList()
    var changed = false
    for (i in out.lastIndex downTo 0) {
        val m = out[i]
        if (m.sender == "me" && !m.unsent) {
            val r = receiptRank(m.status)
            if (r > maxRank) {
                maxRank = r
            } else if (r < maxRank) {
                out[i] = m.copy(status = if (maxRank == 3) "seen" else "delivered")
                changed = true
            }
        }
    }
    return if (changed) out else messages
}

private fun parseNotificationRows(arr: org.json.JSONArray): List<NotificationItem> = buildList {
    for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val id = KruzSupabaseClient.optClean(o, "id") ?: continue
        val kind = (KruzSupabaseClient.optClean(o, "kind") ?: "social").lowercase()
        val actor = o.optJSONObject("actor")
        val aHandle = actor?.let { KruzSupabaseClient.optClean(it, "handle") }.orEmpty()
        val aName = actor?.let { KruzSupabaseClient.optClean(it, "display_name") }
            ?: aHandle.ifBlank { "Kruz" }
        val aTierRaw = (actor?.let { KruzSupabaseClient.optClean(it, "account_tier") } ?: "free").lowercase()
        val aShape = (actor?.let { KruzSupabaseClient.optClean(it, "avatar_shape") } ?: "circle").lowercase()
        val aIsOrg = aTierRaw.startsWith("org_")
        val category = when (kind) {
            "profile_visit" -> "visit"
            "mention", "quote" -> "mention"
            "reply", "comment", "comment_reply" -> "reply"
            "follow" -> "follow"
            "space", "live" -> "space"
            "post", "suggested_post", "suggested", "community_post", "campus", "community_join" -> "campus"
            "tip", "transfer", "subscribe", "market_trade", "withdrawal", "kz_reward" -> "wallet"
            "verification", "affiliate", "account", "system" -> "account"
            "message", "message_reaction", "pinned_message", "group_join", "call", "vibe" -> "chat"
            else -> "social"
        }
        val explicitTab = KruzSupabaseClient.optClean(o, "target_tab")
        val resolvedTab = when {
            !explicitTab.isNullOrBlank() -> explicitTab.lowercase()
            kind == "message" || kind == "call" -> "chat"
            kind in setOf("tip", "transfer", "subscribe", "withdrawal", "kz_reward") -> "wallet"
            else -> "pulse"
        }
        val meta = o.optJSONObject("metadata")
        val targetMediaArr = o.optJSONObject("target_post")?.optJSONArray("media_json")
        val firstMedia = if (targetMediaArr != null && targetMediaArr.length() > 0) targetMediaArr.optJSONObject(0) else null
        val postMediaUrl = meta?.let { KruzSupabaseClient.optClean(it, "post_media_url") }
            ?: firstMedia?.let { KruzSupabaseClient.optClean(it, "thumbnail_url") ?: KruzSupabaseClient.optClean(it, "url") }
        val postMediaCount = meta?.optInt("post_media_count", 0)?.takeIf { it > 0 }
            ?: (targetMediaArr?.length() ?: if (!postMediaUrl.isNullOrBlank()) 1 else 0)
        val postMediaIsVideo = if (meta != null && meta.has("post_media_is_video")) {
            meta.optBoolean("post_media_is_video", false)
        } else {
            firstMedia?.optString("type").equals("video", ignoreCase = true)
        }
        val stickerUrl = meta?.let { KruzSupabaseClient.optClean(it, "sticker_url") }
            ?: meta?.let { m ->
                if (KruzSupabaseClient.optClean(m, "media_type").equals("sticker", ignoreCase = true)) {
                    KruzSupabaseClient.optClean(m, "media_url")
                } else null
            }
        val msgMediaType = meta?.let { KruzSupabaseClient.optClean(it, "media_type") }
            ?: if (!stickerUrl.isNullOrBlank()) "sticker" else null
        val customEmojiUrl = meta?.let { KruzSupabaseClient.optClean(it, "custom_emoji_url") }
        val ceId = meta?.let { KruzSupabaseClient.optClean(it, "custom_emoji_id") }
        if (!ceId.isNullOrBlank() && !customEmojiUrl.isNullOrBlank()) {
            com.kruz.app.ui.components.KruzCustomEmojiRegistry.registerLocal(
                com.kruz.app.model.CustomEmojiItem(
                    id = ceId,
                    shortcode = meta.let { KruzSupabaseClient.optClean(it, "custom_emoji_shortcode") }.orEmpty().ifBlank { "emoji" },
                    imageUrl = customEmojiUrl,
                    isAnimated = meta.optBoolean("custom_emoji_animated", false),
                    creatorId = "",
                ),
            )
        }
        add(
            NotificationItem(
                id = id,
                type = kind,
                category = category,
                actorName = aName,
                actorHandle = aHandle,
                actorInitials = aName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "K" },
                accentHex = if (kind == "verification" || kind == "affiliate" || kind == "system") 0xFFFF4F04L else 0xFF2E323BL,
                actorAvatarUrl = actor?.let { KruzSupabaseClient.optClean(it, "avatar_url") },
                actorIsSquare = aIsOrg && aShape == "square",
                actorVerified = aTierRaw != "free" && aTierRaw.isNotBlank(),
                actorIsGov = aTierRaw == "gov" || aTierRaw == "gov_school",
                affiliatedOrg = actor?.let { KruzSupabaseClient.optClean(it, "affiliated_org") },
                affiliatedOrgAvatarUrl = actor?.let { KruzSupabaseClient.optClean(it, "affiliated_org_avatar_url") },
                title = KruzSupabaseClient.optClean(o, "title") ?: "Notification",
                body = KruzSupabaseClient.optClean(o, "body").orEmpty(),
                timeAgo = fmtRelativeTime(KruzSupabaseClient.optClean(o, "created_at")),
                read = KruzSupabaseClient.optClean(o, "read_at") != null,
                targetTab = resolvedTab,
                targetPostId = KruzSupabaseClient.optClean(o, "target_post_id"),
                targetCommentId = meta?.let { KruzSupabaseClient.optClean(it, "comment_id") },
                actorId = actor?.let { KruzSupabaseClient.optClean(it, "id") } ?: KruzSupabaseClient.optClean(o, "actor_id"),
                targetConversationId = KruzSupabaseClient.optClean(o, "target_conversation_id"),
                targetCommunitySlug = KruzSupabaseClient.optClean(o, "target_community_slug"),
                targetDraftId = meta?.let {
                    KruzSupabaseClient.optClean(it, "draft_id") ?: KruzSupabaseClient.optClean(it, "target_draft_id")
                },
                metadataJson = meta,
                postMediaUrl = postMediaUrl,
                postMediaCount = postMediaCount,
                postMediaIsVideo = postMediaIsVideo,
                stickerUrl = stickerUrl,
                mediaType = msgMediaType,
                customEmojiUrl = customEmojiUrl,
            ),
        )
    }
}

private fun parseRepostedCommentItems(arr: org.json.JSONArray): List<RepostedCommentItem> = buildList {
    for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val cid = o.optString("id")
        val pid = o.optString("post_id")
        if (cid.isBlank() || pid.isBlank()) continue
        val tier = parseTier(KruzSupabaseClient.optClean(o, "account_tier"))
        val isAnon = o.optBoolean("anonymous_mask", false)
        val rHandle = KruzSupabaseClient.optClean(o, "reposter_handle").orEmpty()
        val repAt = KruzSupabaseClient.optClean(o, "reposted_at").orEmpty()
        add(
            RepostedCommentItem(
                id = cid,
                repostKey = "$rHandle:$cid:$repAt",
                reposterHandle = rHandle,
                reposterName = KruzSupabaseClient.optClean(o, "reposter_name") ?: rHandle,
                repostedAt = repAt,
                parentPostId = pid,
                parentPostKind = KruzSupabaseClient.optClean(o, "post_kind") ?: "pulse",
                parentCommunitySlug = KruzSupabaseClient.optClean(o, "community_slug"),
                parentPostSnippet = KruzSupabaseClient.optClean(o, "post_body").orEmpty(),
                parentPostAuthorHandle = KruzSupabaseClient.optClean(o, "post_author_handle").orEmpty(),
                authorName = if (isAnon) "Anonymous" else (KruzSupabaseClient.optClean(o, "display_name") ?: KruzSupabaseClient.optClean(o, "handle") ?: "Member"),
                handle = if (isAnon) "anonymous" else (KruzSupabaseClient.optClean(o, "handle") ?: ""),
                avatarUrl = if (isAnon) null else KruzSupabaseClient.optClean(o, "avatar_url"),
                isSquareAvatar = !isAnon && tier.isOrg && KruzSupabaseClient.optClean(o, "avatar_shape") == "square",
                verified = !isAnon && tier != SubscriptionTier.FREE,
                isOrg = !isAnon && tier.isOrg,
                isGov = !isAnon && tier.isGov,
                affiliatedOrg = if (isAnon) null else KruzSupabaseClient.optClean(o, "affiliated_org"),
                affiliatedOrgAvatarUrl = if (isAnon) null else KruzSupabaseClient.optClean(o, "affiliated_org_avatar_url"),
                body = KruzSupabaseClient.optClean(o, "body").orEmpty(),
                mediaUrl = KruzSupabaseClient.optClean(o, "media_url"),
                timeAgo = fmtRelativeTime(KruzSupabaseClient.optClean(o, "created_at")),
                likes = o.optInt("likes_count", 0),
                reposts = o.optInt("reposts_count", 0),
                quotes = o.optInt("quotes_count", 0),
                liked = o.optBoolean("viewer_liked", false),
                reposted = o.optBoolean("viewer_reposted", false),
                bookmarked = o.optBoolean("viewer_bookmarked", false),
            ),
        )
    }
}

private fun updateReplyTree(
    list: List<PulseReplyItem>,
    replyId: String,
    updater: (PulseReplyItem) -> PulseReplyItem,
): List<PulseReplyItem> = list.map { r ->
    when {
        r.id == replyId -> updater(r)
        r.replies.isNotEmpty() -> r.copy(replies = updateReplyTree(r.replies, replyId, updater))
        else -> r
    }
}

private fun appendReplyTree(
    list: List<PulseReplyItem>,
    parentId: String,
    entry: PulseReplyItem,
): List<PulseReplyItem> = list.map { r ->
    when {
        r.id == parentId -> r.copy(replies = r.replies + entry)
        r.replies.isNotEmpty() -> r.copy(replies = appendReplyTree(r.replies, parentId, entry))
        else -> r
    }
}

private fun updateSquadCommentTree(
    list: List<SquadCommentItem>,
    commentId: String,
    updater: (SquadCommentItem) -> SquadCommentItem,
): List<SquadCommentItem> = list.map { c ->
    when {
        c.id == commentId -> updater(c)
        c.children.isNotEmpty() -> c.copy(children = updateSquadCommentTree(c.children, commentId, updater))
        else -> c
    }
}

private fun fmtRelativeTime(iso: String?): String {
    if (iso.isNullOrBlank()) return "now"
    return runCatching {
        val clean = iso.trim().replace("Z", "")
        val parser = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }
        val d = parser.parse(clean.take(19)) ?: return@runCatching "now"
        val diffSec = ((System.currentTimeMillis() - d.time) / 1000L).coerceAtLeast(0L)
        when {
            diffSec < 60L -> "now"
            diffSec < 3600L -> "${diffSec / 60L}m"
            diffSec < 86_400L -> "${diffSec / 3600L}h"
            diffSec < 604_800L -> "${diffSec / 86_400L}d"
            else -> java.text.SimpleDateFormat("MMM d", java.util.Locale.US).format(d)
        }
    }.getOrDefault("now")
}

private fun parseTier(raw: String?): SubscriptionTier =
    SubscriptionTier.values().firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: SubscriptionTier.FREE

private fun appendSquadCommentTree(
    list: List<SquadCommentItem>,
    parentId: String,
    entry: SquadCommentItem,
): List<SquadCommentItem> = list.map { c ->
    when {
        c.id == parentId -> c.copy(children = c.children + entry)
        c.children.isNotEmpty() -> c.copy(children = appendSquadCommentTree(c.children, parentId, entry))
        else -> c
    }
}

@Composable
private fun DrawerMenuRow(
    icon: ImageVector,
    label: String,
    meta: String? = null,
    isSecondary: Boolean = false,
    pillMeta: Boolean = false,
    onClick: () -> Unit,
) {
    val p = LocalKruzPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (isSecondary) p.inkSecondary else p.inkPrimary,
                modifier = Modifier.size(if (isSecondary) 20.dp else 22.dp),
            )
            Text(
                label,
                color = if (isSecondary) p.inkSecondary else p.inkPrimary,
                fontWeight = if (isSecondary) FontWeight.SemiBold else FontWeight.Bold,
                fontSize = if (isSecondary) 16.sp else 18.sp,
                letterSpacing = (-0.3).sp,
            )
        }
        if (meta != null) {
            if (pillMeta) {
                Row(
                    modifier = Modifier
                        .height(26.dp)
                        .clip(CircleShape)
                        .background(p.bgCard)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(meta, color = p.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Icon(KruzIcons.CaretRightBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(11.dp))
                }
            } else {
                Text(meta, color = p.inkMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private fun parseMonetizationStatusJson(obj: org.json.JSONObject): MonetizationStatusModel {
    val bal = obj.optJSONObject("balances")
    val enr = obj.optJSONObject("enrollment")
    val cfg = obj.optJSONObject("config")
    fun parseGates(arr: org.json.JSONArray?): List<MonetizationGateItem> = buildList {
        if (arr == null) return@buildList
        for (i in 0 until arr.length()) {
            val g = arr.optJSONObject(i) ?: continue
            add(
                MonetizationGateItem(
                    key = g.optString("key"),
                    label = g.optString("label"),
                    current = g.optLong("current", 0L),
                    target = g.optLong("target", 1L),
                    met = g.optBoolean("met", false),
                ),
            )
        }
    }
    val accts = buildList {
        val arr = obj.optJSONArray("accounts")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val a = arr.optJSONObject(i) ?: continue
                add(
                    PayoutAccountItem(
                        id = a.optString("id"),
                        bankCode = a.optString("bank_code"),
                        bankName = a.optString("bank_name"),
                        accountNumber = a.optString("account_number"),
                        accountName = a.optString("account_name"),
                        isDefault = a.optBoolean("is_default", false),
                    ),
                )
            }
        }
    }
    val ledger = buildList {
        val arr = obj.optJSONArray("ledger")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val l = arr.optJSONObject(i) ?: continue
                val meta = l.optJSONObject("metadata")
                val srcRef = l.optString("source_ref")
                val parsedRef = meta?.optString("reference").orEmpty()
                    .ifBlank { srcRef.substringAfter(":", srcRef) }
                add(
                    CashLedgerEntryItem(
                        id = l.optString("id"),
                        entryType = l.optString("entry_type"),
                        amountKobo = l.optLong("amount_kobo", 0L),
                        status = l.optString("status", "available"),
                        title = l.optString("title"),
                        subtitle = l.optString("subtitle"),
                        sourceRef = srcRef,
                        createdAt = l.optString("created_at"),
                        availableAt = l.optString("available_at"),
                        reference = parsedRef,
                        note = meta?.optString("note").orEmpty(),
                    ),
                )
            }
        }
    }
    val vaObj = obj.optJSONObject("virtual_account")
    val virtualAccount = vaObj?.let {
        val accNum = it.optString("account_number")
        if (accNum.isNotBlank()) VirtualAccountModel(
            bankName = it.optString("bank_name"),
            accountNumber = accNum,
            accountName = it.optString("account_name"),
        ) else null
    }
    val spObj = obj.optJSONObject("subscription_plan")
    val subscriptionPlan = spObj?.let {
        val perksList = buildList {
            val arr = it.optJSONArray("perks")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i)
                    if (v.isNotBlank()) add(v)
                }
            }
        }
        CreatorSubPlanModel(
            enabled = it.optBoolean("enabled", false),
            title = it.optString("title", "Supporter Tier"),
            description = it.optString("description", ""),
            monthlyPriceKobo = it.optLong("monthly_price_kobo", 150_000L),
            perks = perksList.ifEmpty { listOf("Subscriber-only posts", "Supporter badge on replies", "Priority DM attention") },
            subscribersCount = it.optInt("subscribers_count", 0),
        )
    }
    val payoutRequests = buildList {
        val arr = obj.optJSONArray("payout_requests")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val r = arr.optJSONObject(i) ?: continue
                add(
                    PayoutRequestModel(
                        id = r.optString("id"),
                        reference = r.optString("reference"),
                        amountKobo = r.optLong("amount_kobo", 0L),
                        transferFeeKobo = r.optLong("transfer_fee_kobo", 0L),
                        stampDutyKobo = r.optLong("stamp_duty_kobo", 0L),
                        netKobo = r.optLong("net_kobo", 0L),
                        status = r.optString("status", "pending_review"),
                        failureReason = r.optString("failure_reason").takeUnless { it == "null" }.orEmpty(),
                        createdAt = r.optString("created_at"),
                    ),
                )
            }
        }
    }
    return MonetizationStatusModel(
        hasPin = obj.optBoolean("has_pin", false),
        virtualAccount = virtualAccount,
        subscriptionPlan = subscriptionPlan,
        availableKobo = bal?.optLong("available_kobo", 0L) ?: 0L,
        pendingKobo = bal?.optLong("pending_kobo", 0L) ?: 0L,
        lifetimeEarnedKobo = bal?.optLong("lifetime_earned_kobo", 0L) ?: 0L,
        estimatedCycleKobo = bal?.optLong("estimated_cycle_kobo", 0L) ?: 0L,
        currentCycleQualityScore = bal?.optLong("current_cycle_quality_score", 0L) ?: 0L,
        currentCycleQualifiedViews = bal?.optInt("current_cycle_qualified_views", 0) ?: 0,
        tierMultiplierBps = bal?.optInt("tier_multiplier_bps", 10000) ?: 10000,
        tipsEnabled = enr?.optBoolean("tips_enabled", false) ?: false,
        rewardsEnabled = enr?.optBoolean("rewards_enabled", false) ?: false,
        tier1Eligible = enr?.optBoolean("tier1_eligible", false) ?: false,
        tier2Eligible = enr?.optBoolean("tier2_eligible", false) ?: false,
        minWithdrawalKobo = cfg?.optLong("min_withdrawal_kobo", 200_000L) ?: 200_000L,
        tier1Gates = parseGates(obj.optJSONArray("tier1_gates")),
        tier2Gates = parseGates(obj.optJSONArray("tier2_gates")),
        accounts = accts,
        payoutRequests = payoutRequests,
        ledger = ledger,
    )
}

@Composable
fun KruzAppRoot(
    initialPreviewRoute: String? = null,
    initialThemeMode: KruzThemeMode = KruzThemeMode.DARK,
    previewData: KruzPreviewData? = null,
    initialDeepLinkUri: Uri? = null,
    deepLinkNonce: Int = 0,
    initialAutoSwitchedHandle: String? = null,
    pipHostState: com.kruz.app.media.KruzPipHostState = remember { com.kruz.app.media.KruzPipHostState() },
) {
    val ctx = LocalContext.current
    val isRobolectric = remember { Build.FINGERPRINT.equals("robolectric", ignoreCase = true) }
    var themeMode by remember {
        mutableStateOf(
            if (initialPreviewRoute == null && !isRobolectric) loadDeviceTheme(ctx, initialThemeMode)
            else initialThemeMode,
        )
    }
    var activeTab by rememberSaveable(
        initialPreviewRoute,
        stateSaver = Saver(
            save = { it.name },
            restore = { raw -> runCatching { KruzTab.valueOf(raw) }.getOrDefault(KruzTab.PULSE) },
        ),
    ) {
        mutableStateOf(
            when (initialPreviewRoute) {
                "squads", "squads_empty", "create_community", "reddit_thread", "share_squad" -> KruzTab.SQUADS
                "vibe", "vibe_connected", "vibe_voice" -> KruzTab.VIBE
                "reels", "tiktok_comments", "share_reel", "reels_repost_note", "reels_repost_pill" -> KruzTab.REELS
                "chat", "chat_room", "chat_room_scrolled", "chat_dm_info", "chat_msg_actions", "create_group", "join_group" -> KruzTab.CHAT
                else -> KruzTab.PULSE
            },
        )
    }
    val cachedProf = remember { if (previewData == null && !isRobolectric) KruzSupabaseClient.loadCachedProfile(ctx) else null }
    var campus by remember { mutableStateOf(KruzSupabaseClient.optClean(cachedProf, "campus") ?: DesignTokens.DEFAULT_CAMPUS) }
    var userName by remember { mutableStateOf(previewData?.userName ?: KruzSupabaseClient.optClean(cachedProf, "display_name") ?: "") }
    var userBio by remember { mutableStateOf(previewData?.userBio ?: KruzSupabaseClient.optClean(cachedProf, "bio") ?: "") }
    var userDept by remember { mutableStateOf(previewData?.userDept ?: KruzSupabaseClient.optClean(cachedProf, "department") ?: "") }
    var userLevel by remember { mutableStateOf(previewData?.userLevel ?: KruzSupabaseClient.optClean(cachedProf, "academic_level") ?: "") }
    var userLocation by remember { mutableStateOf(previewData?.userLocation ?: KruzSupabaseClient.optClean(cachedProf, "location") ?: "") }
    var userWebsite by remember { mutableStateOf(previewData?.userWebsite ?: KruzSupabaseClient.optClean(cachedProf, "website") ?: "") }
    var userBannerRes by remember { mutableStateOf(previewData?.userBannerRes) }
    var userAvatarRes by remember { mutableStateOf(previewData?.userAvatarRes) }
    var userAvatarUri by remember { mutableStateOf<Uri?>(null) }
    var userAvatarUrl by remember { mutableStateOf<String?>(KruzSupabaseClient.optClean(cachedProf, "avatar_url")) }
    var userBannerUrl by remember { mutableStateOf<String?>(KruzSupabaseClient.optClean(cachedProf, "banner_url")) }
    var userAffiliatedOrg by remember { mutableStateOf(previewData?.affiliatedOrg ?: KruzSupabaseClient.optClean(cachedProf, "affiliated_org")) }
    var userAffiliatedOrgAvatarUrl by remember { mutableStateOf(KruzSupabaseClient.optClean(cachedProf, "affiliated_org_avatar_url")) }
    var openCommunityPageSlug by rememberSaveable { mutableStateOf<String?>(null) }
    var initialOpenChatThreadId by remember { mutableStateOf<String?>(null) }
    fun fmtIsoDayMonthYear(iso: String?): String {
        if (iso.isNullOrBlank()) return ""
        return runCatching {
            val parser = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }
            val d = parser.parse(iso.take(19))
            if (d != null) java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.US).format(d) else ""
        }.getOrDefault("")
    }
    var userJoinedDate by remember { mutableStateOf(fmtIsoDayMonthYear(KruzSupabaseClient.optClean(cachedProf, "created_at"))) }
    var userVerifiedSince by remember { mutableStateOf(fmtIsoDayMonthYear(KruzSupabaseClient.optClean(cachedProf, "verified_since"))) }
    var followingCount by remember { mutableIntStateOf(previewData?.followingCount ?: 0) }
    var followersCount by remember { mutableIntStateOf(previewData?.followersCount ?: 0) }
    var karmaCount by remember { mutableIntStateOf(previewData?.karmaCount ?: 0) }
    var userAvatarCropped by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var userBannerCropped by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    val userAvatarBitmap = userAvatarCropped ?: rememberDecodedAvatarBitmap(userAvatarUri)
    var isSquareAvatar by remember { mutableStateOf(false) }

    var communities by remember { mutableStateOf(previewData?.communities ?: emptyList()) }

    var dataSaver by remember { mutableStateOf(true) }
    var expandSpacesNonce by remember { mutableIntStateOf(0) }

    var isHydratingFeed by remember { mutableStateOf(previewData == null && initialPreviewRoute == null && !isRobolectric) }
    var posts by remember { mutableStateOf(previewData?.posts ?: emptyList()) }
    var threads by remember { mutableStateOf(previewData?.threads ?: emptyList()) }
    var reels by remember { mutableStateOf(previewData?.reels ?: emptyList()) }
    val liveViewCounts = remember { mutableStateMapOf<String, Int>() }
    val postAuthorIdMap = remember { mutableStateMapOf<String, String>() }
    var savedDrafts by remember { mutableStateOf<List<PostDraftItem>>(emptyList()) }
    var scheduledPosts by remember { mutableStateOf<List<ScheduledPostItem>>(emptyList()) }
    var composeInitialDraft by remember { mutableStateOf<PostDraftItem?>(null) }
    var composeInitialScheduled by remember { mutableStateOf<ScheduledPostItem?>(null) }
    var feedRefreshNonce by remember { mutableIntStateOf(0) }
    var composeInitialShowDraftsSheet by remember { mutableStateOf(false) }
    var creatorStudioInitialView by remember { mutableStateOf("home") }
    var rankingSignals by remember { mutableStateOf(com.kruz.app.core.KruzRankingSignals()) }
    var rankingEpoch by remember { mutableIntStateOf(0) }
    val telemetryScope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        if (isRobolectric) return@LaunchedEffect
        com.kruz.app.core.KruzFeedTelemetry.configure(
            flush = { arr -> KruzSupabaseClient.batchRecordPostViews(arr) },
            onView = { postId, confirmed ->
                val serverCount = confirmed ?: return@configure
                telemetryScope.launch {
                    if (liveViewCounts[postId] != serverCount) {
                        liveViewCounts[postId] = serverCount
                    }
                }
            },
            onLearn = { authorHandle, topics, dwellMs, skipped, engaged ->
                val delta = when {
                    engaged || dwellMs >= 6_000L -> (0.14 + dwellMs.toDouble() / 25_000.0 + if (engaged) 0.2 else 0.0).coerceAtMost(0.65)
                    skipped && dwellMs < 1_500L -> -0.16
                    else -> 0.0
                }
                if (delta != 0.0 || dwellMs >= 1_500L) {
                    telemetryScope.launch {
                        val nextTopics = rankingSignals.topicWeights.toMutableMap()
                        for (raw in topics) {
                            val k = raw.trim().lowercase()
                            if (k.isNotEmpty()) {
                                nextTopics[k] = ((nextTopics[k] ?: 1.0) + delta).coerceIn(-1.5, 4.0)
                            }
                        }
                        val nextAuthors = rankingSignals.authorSignals.toMutableMap()
                        val ah = authorHandle.removePrefix("@").trim().lowercase()
                        if (ah.isNotEmpty()) {
                            val cur = nextAuthors[ah] ?: com.kruz.app.core.AuthorAffinitySignal()
                            nextAuthors[ah] = cur.copy(
                                score = (cur.score + delta).coerceIn(-1.5, 4.0),
                                dwellMs = cur.dwellMs + dwellMs,
                                views = cur.views + 1,
                                skips = cur.skips + if (skipped) 1 else 0,
                                engagements = cur.engagements + if (engaged) 1 else 0,
                            )
                        }
                        rankingSignals = rankingSignals.copy(topicWeights = nextTopics, authorSignals = nextAuthors)
                    }
                }
            },
        )
    }
    var stories by remember { mutableStateOf(previewData?.stories ?: emptyList()) }
    var spaces by remember { mutableStateOf(previewData?.spaces ?: emptyList()) }
    var vibePeers by remember { mutableStateOf(previewData?.vibePeers ?: emptyList()) }
    var selfStory by remember { mutableStateOf<StoryUserGroup?>(null) }
    var openStoryIdx by remember { mutableStateOf<Int?>(if (initialPreviewRoute == "story_viewer" && stories.isNotEmpty()) 0 else null) }
    var openStorySlideIdx by remember { mutableIntStateOf(0) }
    var liveNotifBanner by remember { mutableStateOf<NotificationItem?>(null) }
    var showStoryComposer by remember { mutableStateOf(initialPreviewRoute == "story_composer") }
    var authStage by remember {
        mutableStateOf<String?>(
            when (initialPreviewRoute) {
                null -> if (previewData == null && !isRobolectric && KruzSupabaseClient.restoreSession(ctx)) null else "welcome"
                "welcome" -> "welcome"
                "login" -> "login"
                "signup_account" -> "signup_1"
                "signup_password" -> "signup_2"
                "signup_username" -> "signup_3"
                "signup_hub", "signup_campus" -> "signup_4"
                "signup_interests" -> "signup_5"
                "signup_starter", "signup_squads" -> "signup_6"
                else -> null
            },
        )
    }
    var oauthOnboardingSeed by remember { mutableStateOf<OAuthOnboardingSeed?>(null) }
    var showSplashOverlay by remember { mutableStateOf(false) }
    var showColdLaunchSplash by remember { mutableStateOf(!isRobolectric && previewData == null && initialPreviewRoute == null) }
    var showCreateSpace by remember { mutableStateOf(false) }
    var openReelId by remember { mutableStateOf<String?>(null) }
    var openReelComments by remember { mutableStateOf(false) }
    var openPulseCommentId by remember { mutableStateOf<String?>(null) }
    var openSquadCommentId by remember { mutableStateOf<String?>(null) }
    var openReelCommentId by remember { mutableStateOf<String?>(null) }
    var commentFocusNonce by remember { mutableIntStateOf(0) }
    val tempToRealCommentIds = remember { mutableMapOf<String, String>() }
    var feedRepostedComments by remember { mutableStateOf<List<RepostedCommentItem>>(emptyList()) }
    var profileInitialVerifiedSheet by remember { mutableStateOf(false) }
    var showAccountSwitcher by remember { mutableStateOf(false) }
    var savedAccounts by remember { mutableStateOf(if (!isRobolectric) KruzSupabaseClient.listSavedAccounts(ctx) else emptyList()) }
    var accountSwitchNonce by remember { mutableIntStateOf(0) }
    var showCallsHub by rememberSaveable(initialPreviewRoute) { mutableStateOf(false) }
    var showGamesHub by rememberSaveable(initialPreviewRoute) { mutableStateOf(false) }
    var activeGlobalGameId by rememberSaveable(initialPreviewRoute) { mutableStateOf<String?>(null) }
    var myCalls by remember { mutableStateOf<List<KruzCallRecord>>(emptyList()) }
    var mutualFriends by remember { mutableStateOf<List<MutualFriendItem>>(emptyList()) }
    var activeCall by remember { mutableStateOf<KruzCallRecord?>(null) }
    var incomingCall by remember { mutableStateOf<KruzCallRecord?>(null) }
    var lastNotifId by remember { mutableStateOf<String?>(null) }
    var showSearch by remember { mutableStateOf(initialPreviewRoute == "search_explore" || initialPreviewRoute == "search_results") }
    var searchInitialTab by remember { mutableIntStateOf(0) }
    var searchInitialQuery by remember { mutableStateOf("") }
    var chats by remember { mutableStateOf(previewData?.chats ?: emptyList()) }
    var discordServers by remember { mutableStateOf(previewData?.discordServers ?: emptyList()) }
    var subscriptionTier by remember { mutableStateOf(previewData?.subscriptionTier ?: SubscriptionTier.FREE) }
    var marketAssets by remember { mutableStateOf(previewData?.marketAssets ?: emptyList()) }
    var kzBalance by remember { mutableStateOf(previewData?.kzBalance ?: 0.0) }
    var lifetimeEarnedKz by remember { mutableStateOf(previewData?.lifetimeEarnedKz ?: 0.0) }
    var streakCount by remember { mutableStateOf(previewData?.streakCount ?: 0) }
    var claimedToday by remember { mutableStateOf(false) }
    var monetizationStatus by remember { mutableStateOf<MonetizationStatusModel?>(null) }
    var ownerModeration by remember {
        mutableStateOf<KruzAccountModerationState?>(
            if (previewData == null && !isRobolectric) {
                val bootUid = KruzSupabaseClient.currentUserId
                if (!bootUid.isNullOrBlank()) {
                    KruzFastCache.loadSnapshot(ctx, bootUid)?.optJSONObject("moderation")?.let { modObj ->
                        val rawAppeal = modObj.optJSONObject("latest_appeal")
                        val appealState = if (rawAppeal != null && rawAppeal.optString("id").isNotBlank()) {
                            KruzAccountAppealState(
                                id = rawAppeal.optString("id"),
                                appealType = KruzSupabaseClient.optClean(rawAppeal, "appeal_type") ?: "suspended",
                                message = KruzSupabaseClient.optClean(rawAppeal, "message").orEmpty(),
                                status = KruzSupabaseClient.optClean(rawAppeal, "status") ?: "pending",
                                reviewerNote = KruzSupabaseClient.optClean(rawAppeal, "reviewer_note").orEmpty(),
                                createdAt = KruzSupabaseClient.optClean(rawAppeal, "created_at").orEmpty(),
                            )
                        } else null
                        val rfArr = modObj.optJSONArray("restricted_features")
                        val rfList = buildList {
                            if (rfArr != null) for (ri in 0 until rfArr.length()) rfArr.optString(ri).takeIf { it.isNotBlank() }?.let { add(it) }
                        }
                        KruzAccountModerationState(
                            accountStatus = KruzSupabaseClient.resolveEffectiveAccountStatus(modObj),
                            isBanned = modObj.optBoolean("is_banned", false),
                            banReason = KruzSupabaseClient.optClean(modObj, "ban_reason").orEmpty(),
                            restrictionReason = KruzSupabaseClient.optClean(modObj, "restriction_reason").orEmpty(),
                            restrictedUntil = KruzSupabaseClient.optClean(modObj, "restricted_until"),
                            restrictedFeatures = rfList,
                            suspendedAt = KruzSupabaseClient.optClean(modObj, "suspended_at"),
                            latestAppeal = appealState,
                        )
                    }
                } else null
            } else null,
        )
    }
    var showAppealSheet by remember { mutableStateOf(false) }
    var tipTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var subTarget by remember { mutableStateOf<Triple<String, String, CreatorSubPlanModel>?>(null) }
    var chatSendTarget by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var rootShowPinSheet by remember { mutableStateOf(false) }
    var appUpdateState by remember { mutableStateOf<com.kruz.app.update.KruzUpdateState>(com.kruz.app.update.KruzUpdateState.Idle) }
    var showUpdateSheet by remember { mutableStateOf(false) }
    var lastVerifiedPaymentRef by remember { mutableStateOf<String?>(null) }
    var showCampusPicker by remember { mutableStateOf(initialPreviewRoute == "campus_picker") }
    var openMarketAssetId by remember { mutableStateOf<String?>(if (initialPreviewRoute == "post_market_sheet") marketAssets.firstOrNull()?.id else null) }
    var walletInitialSection by remember { mutableStateOf("cash") }
    var vibeSessionEvent by remember { mutableStateOf<JSONObject?>(null) }
    var vibeSessionNonce by remember { mutableIntStateOf(0) }
    var vibeMessageEvent by remember { mutableStateOf<JSONObject?>(null) }
    var vibeMessageNonce by remember { mutableIntStateOf(0) }
    var walletTxs by remember { mutableStateOf(previewData?.walletTxs ?: emptyList()) }
    var bookmarkedComments by remember { mutableStateOf<List<BookmarkedCommentItem>>(emptyList()) }
    var aiSwitches by remember { mutableStateOf(KruzConfig.defaultAiSwitches) }
    var notifications by remember { mutableStateOf(previewData?.notifications ?: emptyList()) }
    var userEmail by remember { mutableStateOf(KruzSupabaseClient.currentEmail.orEmpty()) }
    var notifPrefs by remember { mutableStateOf(NotificationPrefs()) }
    var settingsInitialSection by remember { mutableStateOf<String?>(null) }
    var osNotifEnabled by remember { mutableStateOf(if (isRobolectric) true else checkOsNotifEnabled(ctx)) }
    var activeSessionUid by remember { mutableStateOf(KruzSupabaseClient.currentUserId) }
    var activeSessionToken by remember { mutableStateOf(KruzSupabaseClient.accessToken) }
    var activeSpace by remember { mutableStateOf<SpaceItem?>(if (initialPreviewRoute == "space") spaces.firstOrNull() else null) }
    var spaceExpanded by remember { mutableStateOf(initialPreviewRoute == "space" && activeSpace != null) }

    LaunchedEffect(Unit) {
        if (!isRobolectric && com.kruz.app.update.KruzAppUpdater.isSupported) {
            val pending = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.kruz.app.update.KruzAppUpdater.getPendingDownloadedUpdate(ctx)
            }
            if (pending != null) {
                if (com.kruz.app.update.KruzAppUpdater.canInstallPackages(ctx)) {
                    appUpdateState = com.kruz.app.update.KruzUpdateState.ReadyToInstall(pending.info, pending.filePath)
                    showUpdateSheet = true
                    if (pending.awaitingInstallPermission) {
                        com.kruz.app.update.KruzAppUpdater.setAwaitingInstallPermission(ctx, false)
                        val ok = com.kruz.app.update.KruzAppUpdater.launchInstaller(ctx, pending.filePath)
                        if (!ok) {
                            appUpdateState = com.kruz.app.update.KruzUpdateState.Error(
                                pending.info,
                                "Couldn't open the Android installer. Tap \"Download in browser\" below to install directly.",
                            )
                        }
                    }
                    return@LaunchedEffect
                } else if (pending.awaitingInstallPermission) {
                    com.kruz.app.update.KruzAppUpdater.setAwaitingInstallPermission(ctx, false)
                    appUpdateState = com.kruz.app.update.KruzUpdateState.NeedsInstallPermission(pending.info, pending.filePath)
                    showUpdateSheet = true
                    return@LaunchedEffect
                }
            }
            delay(2500L)
            val result = com.kruz.app.update.KruzAppUpdater.checkForUpdate(ctx, force = false)
            if (result is com.kruz.app.update.KruzUpdateState.Available) {
                val cached = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    com.kruz.app.update.KruzAppUpdater.getPendingDownloadedUpdate(ctx)
                }
                appUpdateState = if (cached != null && cached.info.versionCode == result.info.versionCode) {
                    if (com.kruz.app.update.KruzAppUpdater.canInstallPackages(ctx)) {
                        com.kruz.app.update.KruzUpdateState.ReadyToInstall(cached.info, cached.filePath)
                    } else {
                        com.kruz.app.update.KruzUpdateState.NeedsInstallPermission(cached.info, cached.filePath)
                    }
                } else {
                    result
                }
                showUpdateSheet = true
            }
        }
    }
    var spaceRtcConnected by remember { mutableStateOf(false) }
    var spaceRtcSpeakingIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var spaceIsRecording by remember { mutableStateOf(false) }
    var spaceSelfMuted by remember { mutableStateOf(true) }
    var spaceRoleIsStage by remember { mutableStateOf(false) }
    var spaceMicPermGranted by remember {
        mutableStateOf(
            androidx.core.content.ContextCompat.checkSelfPermission(
                ctx,
                android.Manifest.permission.RECORD_AUDIO,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED,
        )
    }
    var spaceEndRecordingNonce by remember { mutableIntStateOf(0) }
    var spaceIsSavingReplay by remember { mutableStateOf(false) }
    var spaceEndFallbackJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var chatRoomOpen by remember { mutableStateOf(initialPreviewRoute in listOf("chat_room", "chat_room_scrolled", "chat_dm_info", "chat_msg_actions")) }
    var squadEditorOpen by remember { mutableStateOf(false) }
    var rootCommunityEditorMode by remember { mutableStateOf<String?>(if (initialPreviewRoute == "create_community") "create" else null) }
    var rootEditingCommunity by remember { mutableStateOf<CommunityItem?>(null) }
    var rootCommunityCampus by remember { mutableStateOf("ALL") }
    var showRootCommCampusPicker by remember { mutableStateOf(false) }
    var groupEditorOpen by remember { mutableStateOf(initialPreviewRoute == "create_group") }

    var openPulsePostId by rememberSaveable(initialPreviewRoute) { mutableStateOf<String?>(if (initialPreviewRoute == "x_thread") posts.firstOrNull()?.id else null) }
    var openSquadPostId by rememberSaveable(initialPreviewRoute) { mutableStateOf<String?>(if (initialPreviewRoute == "reddit_thread") threads.getOrNull(1)?.id ?: threads.firstOrNull()?.id else null) }
    var activePostAnalyticsId by remember { mutableStateOf<String?>(null) }
    var reelsCommentOpen by remember { mutableStateOf(false) }
    LaunchedEffect(activeTab) {
        if (activeTab != KruzTab.REELS) reelsCommentOpen = false
    }
    var selectedSquadCommunity by remember { mutableStateOf<String?>(null) }
    var showSquadSearch by remember { mutableStateOf(false) }

    var activeSheet by rememberSaveable(initialPreviewRoute) {
        mutableStateOf<String?>(
            when (initialPreviewRoute) {
                "settings" -> "settings"
                "notifications" -> "notifications"
                "premium" -> "premium"
                "premium_org" -> "premium_org"
                "creator_studio" -> "creator_studio"
                "post_market" -> "post_market"
                "analytics" -> "analytics"
                "wallet" -> "wallet"
                "bookmarks" -> "bookmarks"
                else -> null
            },
        )
    }
    var showProfile by rememberSaveable(initialPreviewRoute) { mutableStateOf(initialPreviewRoute in listOf("profile", "profile_kz", "edit_profile", "verified_sheet", "connections", "about_account")) }
    var selfHandle by remember { mutableStateOf(previewData?.userHandle ?: "") }
    var profileHandle by remember { mutableStateOf(previewData?.userHandle ?: "") }
    var profileInitialTab by remember { mutableIntStateOf(if (initialPreviewRoute == "profile_kz") 2 else 0) }
    var profileInitialEdit by remember { mutableStateOf(initialPreviewRoute == "edit_profile") }
    var profileInitialConnectionsTab by remember { mutableStateOf<String?>(if (initialPreviewRoute == "connections") "Followers" else null) }
    var showAchievements by remember { mutableStateOf(false) }
    var editTarget by remember { mutableStateOf<com.kruz.app.ui.components.KruzEditTarget?>(null) }
    var editHistoryTarget by remember { mutableStateOf<Triple<String, String, String>?>(null) } // (kind, id, title)
    var achievementsHandle by remember { mutableStateOf("") }
    var achievementsInitialSlug by remember { mutableStateOf<String?>(null) }
    var achievementsItems by remember { mutableStateOf<List<com.kruz.app.model.AchievementItem>>(emptyList()) }
    var achievementsIsOwner by remember { mutableStateOf(false) }
    var achievementsRefreshNonce by remember { mutableIntStateOf(0) }
    var unavailablePostReason by remember { mutableStateOf<com.kruz.app.ui.components.PostTombstoneReason?>(null) }
    var showCompose by rememberSaveable(initialPreviewRoute) { mutableStateOf(initialPreviewRoute == "compose_post" || initialPreviewRoute == "compose_reel" || initialPreviewRoute == "compose_quote" || initialPreviewRoute == "compose_with_photo" || initialPreviewRoute == "compose_thread_photo" || initialPreviewRoute == "compose_multi_media") }
    var composeInitialMode by remember { mutableStateOf(if (initialPreviewRoute == "compose_reel") "Reel" else "Post") }
    var quotedPostForCompose by remember { mutableStateOf<PulsePostItem?>(if (initialPreviewRoute == "compose_quote") posts.firstOrNull() else null) }
    var repostSheetPulse by remember { mutableStateOf<PulsePostItem?>(null) }
    var lastRepostPulse by remember { mutableStateOf<PulsePostItem?>(null) }
    var repostSheetSquad by remember { mutableStateOf<SquadThreadItem?>(null) }
    var lastRepostSquad by remember { mutableStateOf<SquadThreadItem?>(null) }
    var shareSheetPulseId by remember { mutableStateOf<String?>(if (initialPreviewRoute == "share_pulse") posts.firstOrNull()?.id else null) }
    var lastShareSheetPulseId by remember { mutableStateOf<String?>(shareSheetPulseId) }
    var shareSheetSquadId by remember { mutableStateOf<String?>(if (initialPreviewRoute == "share_squad") threads.firstOrNull()?.id else null) }
    var lastShareSheetSquadId by remember { mutableStateOf<String?>(shareSheetSquadId) }
    var shareSheetReelId by remember { mutableStateOf<String?>(if (initialPreviewRoute == "share_reel") reels.firstOrNull()?.id else null) }
    var lastShareSheetReelId by remember { mutableStateOf<String?>(shareSheetReelId) }
    var shareSheetComment by remember { mutableStateOf<com.kruz.app.media.SharedCommentPayload?>(null) }
    var storySharedPostForComposer by remember { mutableStateOf<StorySharedPostData?>(null) }
    var crosspostPickerSquad by remember { mutableStateOf<SquadThreadItem?>(null) }
    var lastCrosspostPickerSquad by remember { mutableStateOf<SquadThreadItem?>(null) }
    var repostedReelNotes by remember {
        mutableStateOf<Map<String, String>>(
            if (initialPreviewRoute == "reels_repost_note" || initialPreviewRoute == "reels_repost_pill") {
                reels.firstOrNull()?.let { mapOf(it.id to "Lagos morning cardio hits different") } ?: emptyMap()
            } else emptyMap(),
        )
    }
    var repostNoteReelId by remember { mutableStateOf<String?>(if (initialPreviewRoute == "reels_repost_note") reels.firstOrNull()?.id else null) }
    var pinnedPostId by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var toastMsg by remember { mutableStateOf<String?>(null) }
    var lastToastText by remember { mutableStateOf("") }
    var toastNonce by remember { mutableIntStateOf(0) }
    fun showToast(msg: String) {
        val trimmed = msg.trim()
        if (trimmed.isEmpty()) return
        val clean = com.kruz.app.util.KruzErrorFormatter.friendly(trimmed, trimmed).trim()
        if (clean.isEmpty()) return
        lastToastText = clean
        toastMsg = clean
        toastNonce += 1
    }
    fun setReelRepostState(
        reelId: String,
        active: Boolean,
        note: String? = null,
        openNoteSheetOnRepost: Boolean = false,
    ) {
        val prevNotes = repostedReelNotes
        val prevShares = reels.find { it.id == reelId }?.shares ?: 0
        val wasReposted = prevNotes.containsKey(reelId)
        val nextNotes = if (active) {
            val nextNote = if (note != null) note.trim().take(120) else prevNotes[reelId].orEmpty()
            prevNotes + (reelId to nextNote)
        } else {
            prevNotes - reelId
        }
        val delta = when {
            active && !wasReposted -> 1
            !active && wasReposted -> -1
            else -> 0
        }
        repostedReelNotes = nextNotes
        if (delta != 0) {
            reels = reels.map {
                if (it.id == reelId) it.copy(shares = (it.shares + delta).coerceAtLeast(0)) else it
            }
        }
        if (active && openNoteSheetOnRepost) {
            repostNoteReelId = reelId
        }
        if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
            scope.launch {
                val res = KruzSupabaseClient.setPostRepost(reelId, active, note)
                if (res.ok) {
                    if (res.active) {
                        repostedReelNotes = repostedReelNotes + (reelId to res.note)
                    } else {
                        repostedReelNotes = repostedReelNotes - reelId
                    }
                    if (res.repostsCount >= 0) {
                        reels = reels.map {
                            if (it.id == reelId) it.copy(shares = res.repostsCount) else it
                        }
                    }
                } else if (res.code == "POST_DELETED" || res.code == "POST_NOT_FOUND") {
                    repostedReelNotes = repostedReelNotes - reelId
                    reels = reels.filterNot { it.id == reelId }
                    showToast(res.message ?: "This reel is no longer available.")
                } else {
                    repostedReelNotes = prevNotes
                    reels = reels.map {
                        if (it.id == reelId) it.copy(shares = prevShares) else it
                    }
                    showToast(res.message ?: "Could not update repost. Please try again.")
                }
            }
        }
    }
    LaunchedEffect(toastMsg, toastNonce) {
        val cur = toastMsg
        if (cur.isNullOrBlank()) {
            if (cur != null) toastMsg = null
            return@LaunchedEffect
        }
        delay(3000L)
        toastMsg = null
    }
    val notifPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        osNotifEnabled = granted || checkOsNotifEnabled(ctx)
        if (granted) {
            showToast("Notifications enabled")
            com.kruz.app.push.KruzFirebaseMessagingService.trySyncFcmToken(ctx)
        }
    }

    var openMediaPayload by remember {
        mutableStateOf<KruzMediaViewerPayload?>(
            if (initialPreviewRoute == "media_lightbox") {
                val p0 = posts.firstOrNull { it.effectiveMedia.size >= 2 }
                    ?: posts.firstOrNull { it.effectiveMedia.isNotEmpty() }
                p0?.let {
                    KruzMediaViewerPayload(
                        items = it.effectiveMedia,
                        initialIndex = 0,
                        authorName = it.authorName,
                        authorHandle = it.handle,
                        caption = it.body,
                        likes = it.likes,
                        reposts = it.reposts,
                        replies = it.replies.size,
                    )
                }
            } else null,
        )
    }
    var browserUrl by remember {
        mutableStateOf<String?>(if (initialPreviewRoute == "in_app_browser") "https://app.kruzsocial.xyz/terms" else null)
    }
    val drawerState = rememberDrawerState(if (initialPreviewRoute == "drawer") DrawerValue.Open else DrawerValue.Closed)

    // Deep link handler for https://app.kruzsocial.xyz/(post|p|u|k|g)/... and kruz://...
    fun resetAccountState() {
        userAvatarCropped = null
        userBannerCropped = null
        userAvatarUri = null
        userAvatarRes = null
        userBannerRes = null
        userAvatarUrl = null
        userBannerUrl = null
        userBio = ""
        userDept = ""
        userLevel = ""
        userLocation = ""
        userWebsite = ""
        userAffiliatedOrg = null
        userAffiliatedOrgAvatarUrl = null
        userJoinedDate = ""
        userVerifiedSince = ""
        userEmail = ""
        monetizationStatus = null
        ownerModeration = null
        showAppealSheet = false
        tipTarget = null
        subTarget = null
        chatSendTarget = null
        rootShowPinSheet = false
        notifPrefs = NotificationPrefs()
        lastNotifId = null
        pinnedPostId = null
        profileHandle = ""
        profileInitialConnectionsTab = null
        showAchievements = false
        achievementsHandle = ""
        achievementsInitialSlug = null
        achievementsItems = emptyList()
        achievementsIsOwner = false
        subscriptionTier = SubscriptionTier.FREE
        isSquareAvatar = false
        followersCount = 0
        followingCount = 0
        karmaCount = 0
        kzBalance = 0.0
        lifetimeEarnedKz = 0.0
        streakCount = 0
        claimedToday = false
        walletTxs = emptyList()
        selfStory = null
        stories = emptyList()
        bookmarkedComments = emptyList()
        quotedPostForCompose = null
        chats = emptyList()
        notifications = emptyList()
        openCommunityPageSlug = null
        initialOpenChatThreadId = null
    }

    LaunchedEffect(authStage) {
        if (!isRobolectric && authStage == null && KruzSupabaseClient.isSignedIn) {
            val revoked = KruzSupabaseClient.checkMyDeviceSession(ctx).getOrDefault(false)
            if (revoked) {
                KruzSupabaseClient.signOut(ctx)
                resetAccountState()
                posts = emptyList()
                threads = emptyList()
                reels = emptyList()
                stories = emptyList()
                marketAssets = emptyList()
                walletTxs = emptyList()
                selfHandle = ""
                userName = ""
                activeSheet = null
                showProfile = false
                authStage = "welcome"
                showToast("This device was signed out from another session.")
                return@LaunchedEffect
            }
            KruzSupabaseClient.registerLoginSession(ctx, isNewLogin = false)
            KruzSupabaseClient.fetchMyOnboardingState().onSuccess { st ->
                if (!st.onboardingCompleted) {
                    oauthOnboardingSeed = OAuthOnboardingSeed(
                        provider = st.provider.ifBlank { "google" },
                        email = st.email,
                        fullName = st.displayName,
                        avatarUrl = st.avatarUrl,
                        handle = st.handle,
                    )
                    authStage = "signup_1"
                }
            }
        }
        if (!isRobolectric && authStage == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val enabled = checkOsNotifEnabled(ctx)
            osNotifEnabled = enabled
            if (!enabled) {
                val pPrefs = ctx.getSharedPreferences("kruz_ui_prefs", android.content.Context.MODE_PRIVATE)
                if (!pPrefs.getBoolean("asked_post_notif", false)) {
                    pPrefs.edit().putBoolean("asked_post_notif", true).apply()
                    runCatching { notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                }
            }
        }
    }

    /**
     * Propagate live identity updates (name, handle, avatar, banner, badges) across in-memory
     * surfaces and cached/saved account metadata. Intentionally preserves historical `campus`
     * on existing posts, squad threads, and reels — only stories and new posts use the new campus.
     */
    fun propagateSelfProfile(
        matchHandle: String = selfHandle,
        nextName: String = userName,
        nextHandle: String = selfHandle,
        nextCampus: String = campus,
        nextAvatarUrl: String? = userAvatarUrl,
        nextBannerUrl: String? = userBannerUrl,
        nextBio: String = userBio,
        nextSquare: Boolean = isSquareAvatar,
        nextTier: SubscriptionTier = subscriptionTier,
        nextAffil: String? = userAffiliatedOrg,
        nextAffilAvatar: String? = userAffiliatedOrgAvatarUrl,
    ) {
        val oldNorm = matchHandle.removePrefix("@").lowercase()
        val newNorm = nextHandle.removePrefix("@").lowercase()
        val isMine: (String) -> Boolean = { h ->
            val clean = h.removePrefix("@").lowercase()
            clean.isNotBlank() && (clean == oldNorm || clean == newNorm)
        }
        val nextInit = nextName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "K" }
        val nextVerified = nextTier != SubscriptionTier.FREE
        val nextGov = nextTier.isGov
        val effSq = nextSquare && nextTier.isOrg

        if (oldNorm.isNotBlank() || newNorm.isNotBlank()) {
            posts = posts.map { p ->
                val updatedReplies = p.replies.map { r ->
                    if (isMine(r.handle)) {
                        r.copy(
                            authorName = nextName.ifBlank { r.authorName },
                            handle = nextHandle.ifBlank { r.handle },
                            initials = nextInit,
                            avatarUrl = nextAvatarUrl,
                            isSquareAvatar = effSq,
                            verified = nextVerified,
                            isGov = nextGov,
                            affiliatedOrg = nextAffil,
                            affiliatedOrgAvatarUrl = nextAffilAvatar,
                        )
                    } else r
                }
                val updatedQuote = p.quotedPost?.let { q ->
                    if (isMine(q.handle)) {
                        q.copy(
                            authorName = nextName.ifBlank { q.authorName },
                            handle = nextHandle.ifBlank { q.handle },
                            initials = nextInit,
                            avatarUrl = nextAvatarUrl,
                            isSquareAvatar = effSq,
                            verified = nextVerified,
                            isGov = nextGov,
                            affiliatedOrg = nextAffil,
                            affiliatedOrgAvatarUrl = nextAffilAvatar,
                        )
                    } else q
                }
                if (isMine(p.handle)) {
                    p.copy(
                        authorName = nextName.ifBlank { p.authorName },
                        handle = nextHandle.ifBlank { p.handle },
                        initials = nextInit,
                        avatarUrl = nextAvatarUrl,
                        isSquareAvatar = effSq,
                        verified = nextVerified,
                        isGov = nextGov,
                        affiliatedOrg = nextAffil,
                        affiliatedOrgAvatarUrl = nextAffilAvatar,
                        replies = updatedReplies,
                        quotedPost = updatedQuote,
                    )
                } else if (updatedReplies != p.replies || updatedQuote != p.quotedPost) {
                    p.copy(replies = updatedReplies, quotedPost = updatedQuote)
                } else p
            }

            fun patchSquadComments(list: List<SquadCommentItem>): List<SquadCommentItem> = list.map { c ->
                val nested = patchSquadComments(c.children)
                if (!c.anonymousMask && isMine(c.author)) {
                    c.copy(
                        author = nextHandle.ifBlank { c.author },
                        authorAvatarUrl = nextAvatarUrl,
                        authorIsSquare = effSq,
                        authorVerified = nextVerified,
                        authorIsGov = nextGov,
                        affiliatedOrg = nextAffil,
                        affiliatedOrgAvatarUrl = nextAffilAvatar,
                        children = nested,
                    )
                } else if (nested != c.children) c.copy(children = nested) else c
            }

            threads = threads.map { t ->
                val patchedComments = patchSquadComments(t.comments)
                if (!t.anonymousMask && isMine(t.author)) {
                    t.copy(
                        author = nextHandle.ifBlank { t.author },
                        authorAvatarUrl = nextAvatarUrl,
                        authorIsSquare = effSq,
                        authorVerified = nextVerified,
                        authorIsGov = nextGov,
                        affiliatedOrg = nextAffil,
                        affiliatedOrgAvatarUrl = nextAffilAvatar,
                        comments = patchedComments,
                    )
                } else if (patchedComments != t.comments) t.copy(comments = patchedComments) else t
            }

            reels = reels.map { r ->
                val patchedComments = r.comments.map { c ->
                    if (isMine(c.user)) {
                        c.copy(
                            user = nextHandle.ifBlank { c.user },
                            initials = nextInit,
                            avatarUrl = nextAvatarUrl,
                            isVerified = nextVerified,
                            isOrg = nextTier.isOrg,
                            isGov = nextGov,
                            affiliatedOrg = nextAffil,
                            affiliatedOrgAvatarUrl = nextAffilAvatar,
                        )
                    } else c
                }
                if (isMine(r.creatorHandle)) {
                    r.copy(
                        creatorName = nextName.ifBlank { r.creatorName },
                        creatorHandle = nextHandle.ifBlank { r.creatorHandle },
                        creatorInitials = nextInit,
                        creatorAvatarUrl = nextAvatarUrl,
                        creatorIsSquare = effSq,
                        creatorVerified = nextVerified,
                        creatorIsOrg = nextTier.isOrg,
                        creatorIsGov = nextGov,
                        affiliatedOrg = nextAffil,
                        affiliatedOrgAvatarUrl = nextAffilAvatar,
                        comments = patchedComments,
                    )
                } else if (patchedComments != r.comments) r.copy(comments = patchedComments) else r
            }
        }

        selfStory = selfStory?.copy(
            authorName = nextName.ifBlank { selfStory!!.authorName },
            handle = nextHandle.ifBlank { selfStory!!.handle },
            campus = nextCampus,
            initials = nextInit,
            avatarUrl = nextAvatarUrl,
            isSquareAvatar = effSq,
            verified = nextVerified,
            isGov = nextGov,
            affiliatedOrg = nextAffil,
            affiliatedOrgAvatarUrl = nextAffilAvatar,
        )
        stories = stories.map { s ->
            if (s.isSelf || isMine(s.handle)) {
                s.copy(
                    authorName = nextName.ifBlank { s.authorName },
                    handle = nextHandle.ifBlank { s.handle },
                    campus = nextCampus,
                    initials = nextInit,
                    avatarUrl = nextAvatarUrl,
                    isSquareAvatar = effSq,
                    verified = nextVerified,
                    isGov = nextGov,
                    affiliatedOrg = nextAffil,
                    affiliatedOrgAvatarUrl = nextAffilAvatar,
                )
            } else s
        }

        KruzSupabaseClient.upsertSavedAccount(
            ctx,
            displayName = nextName,
            handle = nextHandle,
            avatarUrl = nextAvatarUrl,
            accountTier = nextTier.name.lowercase(),
            avatarShape = if (effSq) "square" else "circle",
            affiliatedOrg = nextAffil ?: "",
            affiliatedOrgAvatarUrl = nextAffilAvatar ?: "",
        )
        savedAccounts = KruzSupabaseClient.listSavedAccounts(ctx)
        KruzSupabaseClient.loadCachedProfile(ctx)?.let { cached ->
            cached.put("display_name", nextName.take(50))
            cached.put("handle", nextHandle)
            cached.put("campus", nextCampus)
            cached.put("bio", nextBio)
            cached.put("avatar_url", nextAvatarUrl ?: org.json.JSONObject.NULL)
            cached.put("banner_url", nextBannerUrl ?: org.json.JSONObject.NULL)
            cached.put("avatar_shape", if (effSq) "square" else "circle")
            cached.put("account_tier", nextTier.name.lowercase())
            cached.put("affiliated_org", nextAffil ?: org.json.JSONObject.NULL)
            cached.put("affiliated_org_avatar_url", nextAffilAvatar ?: org.json.JSONObject.NULL)
            KruzSupabaseClient.saveCachedProfile(ctx, cached)
        }
    }

    val shortcutSyncKey = remember(communities, chats) {
        val topComm = communities.firstOrNull { it.joined } ?: communities.firstOrNull()
        val topChat = chats.firstOrNull { it.id.isNotBlank() }
        "${topComm?.slug.orEmpty()}|${topComm?.name.orEmpty()}|${topChat?.id.orEmpty()}|${topChat?.name.orEmpty()}"
    }
    LaunchedEffect(shortcutSyncKey, authStage) {
        if (!isRobolectric && authStage == null && (communities.isNotEmpty() || chats.isNotEmpty())) {
            val appCtx = ctx.applicationContext
            val commSnap = communities.take(12)
            val chatSnap = chats.take(4)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.kruz.app.util.KruzShortcutsHelper.syncDynamicShortcuts(appCtx, commSnap, chatSnap)
            }
        }
    }

    LaunchedEffect(initialAutoSwitchedHandle) {
        if (!initialAutoSwitchedHandle.isNullOrBlank()) {
            showToast("Switched to @${initialAutoSwitchedHandle.removePrefix("@")}")
        }
    }

    suspend fun maybeSwitchAccountForUri(uri: Uri): Boolean {
        val targetUid = uri.getQueryParameter("acct")?.trim().orEmpty()
        if (targetUid.isBlank() || targetUid == KruzSupabaseClient.currentUserId) return true
        val targetHandleHint = uri.getQueryParameter("acct_handle")?.trim()?.removePrefix("@").orEmpty()
        val saved = KruzSupabaseClient.listSavedAccounts(ctx)
        val match = saved.firstOrNull { it.userId == targetUid }
        if (match == null) {
            showToast("Sign in to ${if (targetHandleHint.isNotBlank()) "@$targetHandleHint" else "that account"} to view this notification")
            showAccountSwitcher = true
            return false
        }
        if (!KruzSupabaseClient.switchAccount(ctx, targetUid)) return false
        val ok = if (!isRobolectric) KruzSupabaseClient.validateSession(ctx) else true
        if (!ok) {
            showToast("Please sign in to @${match.handle} again")
            showAccountSwitcher = true
            return false
        }
        savedAccounts = KruzSupabaseClient.listSavedAccounts(ctx)
        resetAccountState()
        authStage = null
        accountSwitchNonce += 1
        showToast("Switched to @${match.handle}")
        return true
    }

    var lastHandledShortcutNonce by remember { mutableIntStateOf(-1) }
    LaunchedEffect(initialDeepLinkUri, deepLinkNonce) {
        val uri = initialDeepLinkUri ?: return@LaunchedEffect
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        if (scheme == "kruz" && host == "shortcut" && deepLinkNonce != lastHandledShortcutNonce) {
            lastHandledShortcutNonce = deepLinkNonce
            if (!maybeSwitchAccountForUri(uri)) return@LaunchedEffect
            if (!KruzSupabaseClient.isSignedIn) {
                showToast("Sign in to continue")
                return@LaunchedEffect
            }
            val segs = uri.pathSegments
            val action = segs.firstOrNull()?.lowercase().orEmpty()
            authStage = null
            activeSheet = null
            showProfile = false
            showCallsHub = false
            showCreateSpace = false
            openPulsePostId = null
            openSquadPostId = null
            openCommunityPageSlug = null
            chatRoomOpen = false
            when (action) {
                "premium" -> {
                    activeSheet = "premium"
                }
                "search" -> {
                    searchInitialTab = 0
                    showSearch = true
                }
                "post" -> {
                    composeInitialMode = "Post"
                    showCompose = true
                }
                "squads" -> {
                    selectedSquadCommunity = "Popular"
                    activeTab = KruzTab.SQUADS
                }
                "community" -> {
                    val rawSlug = segs.getOrNull(1)?.trim().orEmpty()
                    if (rawSlug.isNotBlank()) {
                        val norm = if (rawSlug.startsWith("k/", ignoreCase = true)) rawSlug else "k/$rawSlug"
                        selectedSquadCommunity = norm
                        openCommunityPageSlug = norm
                    }
                    activeTab = KruzTab.SQUADS
                }
                "chat" -> {
                    activeTab = KruzTab.CHAT
                    segs.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { initialOpenChatThreadId = it }
                }
                "reels" -> {
                    activeTab = KruzTab.REELS
                }
                "vibe" -> {
                    activeTab = KruzTab.VIBE
                }
                "games" -> {
                    showGamesHub = true
                }
                "game" -> {
                    val gid = segs.getOrNull(1)?.trim().orEmpty()
                    if (gid.isNotBlank()) {
                        showGamesHub = false
                        activeGlobalGameId = gid
                    } else {
                        showGamesHub = true
                    }
                }
                "calls" -> {
                    showCallsHub = true
                    if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                        scope.launch {
                            myCalls = parseCallRecords(KruzSupabaseClient.listMyCalls())
                            mutualFriends = parseMutualFriends(KruzSupabaseClient.listMutualFriends())
                        }
                    }
                }
                "call" -> {
                    if (!isRobolectric) com.kruz.app.push.KruzIncomingCallService.stop(ctx)
                    val callId = segs.getOrNull(1)?.trim().orEmpty()
                    val accept = uri.getQueryParameter("accept") == "1"
                    if (accept && callId.isNotBlank() && KruzSupabaseClient.isSignedIn) {
                        scope.launch {
                            KruzSupabaseClient.respondToCall(callId, "join")
                            val updated = parseCallRecords(KruzSupabaseClient.listMyCalls())
                            myCalls = updated
                            val found = updated.firstOrNull { it.id == callId }
                                ?: incomingCall?.takeIf { it.id == callId }
                                ?: KruzCallRecord(
                                    id = callId,
                                    hostId = "",
                                    callType = "voice",
                                    mode = "direct",
                                    title = "Kruz Call",
                                    status = "active",
                                    inviteCode = "",
                                    scheduledFor = null,
                                    myStatus = "joined",
                                    participants = emptyList(),
                                )
                            activeCall = found
                            incomingCall = null
                        }
                    } else {
                        showCallsHub = true
                        if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                            scope.launch {
                                myCalls = parseCallRecords(KruzSupabaseClient.listMyCalls())
                                mutualFriends = parseMutualFriends(KruzSupabaseClient.listMutualFriends())
                            }
                        }
                    }
                }
                "space" -> {
                    val sid = segs.getOrNull(1)?.trim().orEmpty()
                    val replayEngine = com.kruz.app.media.KruzSpaceReplayEngine
                    if (uri.getQueryParameter("replay") == "1" || (sid.isNotBlank() && replayEngine.activeSpace?.id == sid)) {
                        replayEngine.expand()
                    } else if (activeSpace != null) {
                        spaceExpanded = true
                    }
                }
                "wallet" -> {
                    walletInitialSection = if (uri.getQueryParameter("section") == "kz") "kz" else "cash"
                    activeSheet = "wallet"
                }
                "draft" -> {
                    val draftId = segs.getOrNull(1)?.trim().orEmpty()
                    val draftKind = uri.getQueryParameter("kind").orEmpty().lowercase()
                    composeInitialShowDraftsSheet = false
                    val localMatch = savedDrafts.firstOrNull { it.id == draftId }
                    if (localMatch != null) {
                        composeInitialDraft = localMatch
                        composeInitialMode = when (localMatch.kind.lowercase()) {
                            "squad" -> "Squad"
                            "reel" -> "Reel"
                            else -> "Post"
                        }
                        showCompose = true
                    } else if (!isRobolectric && draftId.isNotBlank() && KruzSupabaseClient.isSignedIn) {
                        scope.launch {
                            val fetched = KruzSupabaseClient.fetchPostDraftById(draftId)
                            composeInitialDraft = fetched
                            composeInitialMode = when ((fetched?.kind ?: draftKind).lowercase()) {
                                "squad" -> "Squad"
                                "reel" -> "Reel"
                                else -> "Post"
                            }
                            if (fetched == null) {
                                composeInitialShowDraftsSheet = true
                            }
                            showCompose = true
                        }
                    } else {
                        composeInitialDraft = null
                        composeInitialShowDraftsSheet = true
                        composeInitialMode = when (draftKind) {
                            "squad" -> "Squad"
                            "reel" -> "Reel"
                            else -> "Post"
                        }
                        showCompose = true
                    }
                }
                "drafts" -> {
                    creatorStudioInitialView = "drafts"
                    activeSheet = "creator_studio"
                }
                "notifications" -> {
                    activeSheet = "notifications"
                }
            }
        }
    }

    var lastHandledDeepLinkNonce by remember { mutableIntStateOf(-1) }
    LaunchedEffect(initialDeepLinkUri, deepLinkNonce, posts.size, threads.size, reels.size) {
        val uri = initialDeepLinkUri ?: return@LaunchedEffect
        if (deepLinkNonce == lastHandledDeepLinkNonce) return@LaunchedEffect
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        if (scheme == "kruz" && host == "shortcut") return@LaunchedEffect
        // Handle Paystack checkout callback: kruz://payment/callback?paystack_ref=...
        if (scheme == "kruz" && host == "payment") {
            lastHandledDeepLinkNonce = deepLinkNonce
            val ref = uri.getQueryParameter("paystack_ref") ?: uri.getQueryParameter("reference") ?: uri.getQueryParameter("trxref")
            browserUrl = null
            if (!ref.isNullOrBlank() && ref != lastVerifiedPaymentRef) {
                lastVerifiedPaymentRef = ref
                KruzSupabaseClient.verifyPaystackPayment(ref).onSuccess { res ->
                    if (res.optBoolean("ok", false) && res.optString("status") == "success") {
                        showToast("Payment verified! Subscription activated.")
                        KruzSupabaseClient.fetchMonetizationStatus().onSuccess { monetizationStatus = parseMonetizationStatusJson(it) }
                        accountSwitchNonce += 1
                    } else {
                        showToast(res.optString("error").ifBlank { "Payment verification pending." })
                    }
                }.onFailure { err ->
                    showToast(err.message ?: "Payment verification failed.")
                }
            }
            return@LaunchedEffect
        }
        // Handle Google OAuth PKCE / implicit callback: kruz://auth/callback
        if (scheme == "kruz" && host == "auth") {
            lastHandledDeepLinkNonce = deepLinkNonce
            val code = uri.getQueryParameter("code")
            val frag = uri.fragment.orEmpty()
            val errDesc = uri.getQueryParameter("error_description") ?: uri.getQueryParameter("error")
            if (!errDesc.isNullOrBlank()) {
                showToast(errDesc)
                return@LaunchedEffect
            }
            val ok = when {
                !code.isNullOrBlank() -> KruzSupabaseClient.exchangeOAuthCode(ctx, code).isSuccess
                frag.contains("access_token=") -> {
                    val params = frag.split("&").mapNotNull {
                        val idx = it.indexOf('=')
                        if (idx > 0) it.substring(0, idx) to android.net.Uri.decode(it.substring(idx + 1)) else null
                    }.toMap()
                    val at = params["access_token"].orEmpty()
                    val rt = params["refresh_token"].orEmpty()
                    if (at.isNotBlank()) KruzSupabaseClient.completeOAuthImplicit(ctx, at, rt).isSuccess else false
                }
                else -> false
            }
            if (ok) {
                com.kruz.app.push.KruzFirebaseMessagingService.trySyncFcmToken(ctx)
                runCatching { KruzSupabaseClient.registerLoginSession(ctx, isNewLogin = true) }
                val st = KruzSupabaseClient.fetchMyOnboardingState().getOrNull()
                if (st != null && !st.onboardingCompleted) {
                    oauthOnboardingSeed = OAuthOnboardingSeed(
                        provider = st.provider.ifBlank { "google" },
                        email = st.email,
                        fullName = st.displayName,
                        avatarUrl = st.avatarUrl,
                        handle = st.handle,
                    )
                    authStage = "signup_1"
                    showToast("Signed in with Google. Finish setting up your account.")
                } else {
                    oauthOnboardingSeed = null
                    resetAccountState()
                    accountSwitchNonce += 1
                    authStage = null
                    showToast("Signed in with Google")
                }
            } else {
                showToast("Could not complete Google sign-in")
            }
            return@LaunchedEffect
        }
        val (kind, target) = if (scheme == "kruz") {
            val seg = uri.pathSegments.firstOrNull().orEmpty()
            host to seg
        } else {
            val segs = uri.pathSegments
            if (segs.size >= 2) segs[0].lowercase() to segs[1] else "" to ""
        }
        if (target.isBlank()) return@LaunchedEffect
        if (!maybeSwitchAccountForUri(uri)) {
            lastHandledDeepLinkNonce = deepLinkNonce
            return@LaunchedEffect
        }
        when (kind) {
            "post", "p" -> {
                authStage = null
                val hintedKind = uri.getQueryParameter("post_kind")?.lowercase().orEmpty()
                val commentId = uri.getQueryParameter("comment_id")?.takeIf { it.isNotBlank() }
                val commSlug = uri.getQueryParameter("community_slug")?.takeIf { it.isNotBlank() }
                if (!commentId.isNullOrBlank() || !commSlug.isNullOrBlank()) {
                    showProfile = false
                    showSearch = false
                    activeSheet = null
                    openMediaPayload = null
                    val resolvedKind = when {
                        hintedKind in setOf("reel", "squad", "pulse") -> hintedKind
                        reels.any { it.id == target } -> "reel"
                        threads.any { it.id == target } -> "squad"
                        posts.any { it.id == target } -> "pulse"
                        !isRobolectric && KruzSupabaseClient.isSignedIn ->
                            KruzSupabaseClient.fetchPostsByIds(listOf(target)).optJSONObject(0)?.optString("kind")?.lowercase().orEmpty()
                        else -> "pulse"
                    }
                    commentFocusNonce += 1
                    when (resolvedKind) {
                        "reel" -> {
                            activeTab = KruzTab.REELS
                            openReelId = target
                            openReelComments = commentId != null
                            openReelCommentId = commentId
                        }
                        "squad" -> {
                            if (!commSlug.isNullOrBlank()) {
                                selectedSquadCommunity = if (commSlug.startsWith("k/", ignoreCase = true)) commSlug else "k/$commSlug"
                            }
                            activeTab = KruzTab.SQUADS
                            openSquadPostId = target
                            openSquadCommentId = commentId
                        }
                        else -> {
                            activeTab = KruzTab.PULSE
                            openPulsePostId = target
                            openPulseCommentId = commentId
                        }
                    }
                    lastHandledDeepLinkNonce = deepLinkNonce
                } else when {
                    posts.any { it.id == target } -> {
                        activeTab = KruzTab.PULSE
                        openPulsePostId = target
                        lastHandledDeepLinkNonce = deepLinkNonce
                    }
                    threads.any { it.id == target } -> {
                        activeTab = KruzTab.SQUADS
                        openSquadPostId = target
                        lastHandledDeepLinkNonce = deepLinkNonce
                    }
                    reels.any { it.id == target } -> {
                        activeTab = KruzTab.REELS
                        openReelId = target
                        openReelComments = false
                        lastHandledDeepLinkNonce = deepLinkNonce
                    }
                    hintedKind == "reel" -> {
                        activeTab = KruzTab.REELS
                        openReelId = target
                        openReelComments = false
                        lastHandledDeepLinkNonce = deepLinkNonce
                    }
                    hintedKind == "squad" -> {
                        activeTab = KruzTab.SQUADS
                        openSquadPostId = target
                        lastHandledDeepLinkNonce = deepLinkNonce
                    }
                    !isRobolectric && KruzSupabaseClient.isSignedIn -> {
                        val fetched = KruzSupabaseClient.fetchPostsByIds(listOf(target)).optJSONObject(0)
                        when (fetched?.optString("kind")?.lowercase()) {
                            "reel" -> { activeTab = KruzTab.REELS; openReelId = target; openReelComments = false }
                            "squad" -> { activeTab = KruzTab.SQUADS; openSquadPostId = target }
                            else -> { activeTab = KruzTab.PULSE; openPulsePostId = target }
                        }
                        lastHandledDeepLinkNonce = deepLinkNonce
                    }
                    else -> {
                        activeTab = KruzTab.PULSE
                        openPulsePostId = target
                        lastHandledDeepLinkNonce = deepLinkNonce
                    }
                }
            }
            "u" -> {
                authStage = null
                val normHandle = target.removePrefix("@")
                val segs = uri.pathSegments
                val achIdx = if (scheme == "kruz") 1 else 2
                val achSlug = if (segs.size > achIdx + 1 && segs[achIdx].equals("achievements", ignoreCase = true)) segs[achIdx + 1] else null
                val isAchRoute = segs.size > achIdx && segs[achIdx].equals("achievements", ignoreCase = true)
                profileHandle = normHandle
                profileInitialTab = 0
                profileInitialConnectionsTab = null
                showProfile = true
                if (isAchRoute) {
                    achievementsHandle = normHandle
                    achievementsInitialSlug = achSlug
                    achievementsIsOwner = selfHandle.isNotBlank() && normHandle.equals(selfHandle, ignoreCase = true)
                    showAchievements = true
                }
                lastHandledDeepLinkNonce = deepLinkNonce
            }
            "k" -> {
                authStage = null
                val norm = "k/${target.removePrefix("k/")}"
                selectedSquadCommunity = norm
                openCommunityPageSlug = norm
                activeTab = KruzTab.SQUADS
                lastHandledDeepLinkNonce = deepLinkNonce
            }
            "g" -> {
                authStage = null
                activeTab = KruzTab.CHAT
                showToast("Group invite: $target")
                lastHandledDeepLinkNonce = deepLinkNonce
            }
        }
    }

    // Live Supabase hydration + automatic 8-second realtime sync (no closing/reopening app!)
    LaunchedEffect(authStage, accountSwitchNonce, feedRefreshNonce) {
        if (previewData != null || initialPreviewRoute != null || isRobolectric || authStage != null) return@LaunchedEffect
        try {
        com.kruz.app.push.KruzNotificationHelper.ensureChannels(ctx)
        val initialUid = KruzSupabaseClient.currentUserId
        // Stage 0: immediately warm top cached Reel video heads from disk snapshot before network returns
        if (!initialUid.isNullOrBlank()) {
            val cachedFeed = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                KruzFastCache.loadFeedSnapshot(ctx, initialUid)
            }
            val cachedReelUrls = cachedFeed?.optJSONArray("reel_urls")
            if (cachedReelUrls != null && cachedReelUrls.length() > 0) {
                val urls = buildList {
                    for (ri in 0 until minOf(2, cachedReelUrls.length())) {
                        cachedReelUrls.optString(ri).takeIf { it.startsWith("http") }?.let { add(it) }
                    }
                }
                if (urls.isNotEmpty()) {
                    com.kruz.app.ui.components.KruzVideoDiskCache.prefetchPrioritized(ctx, urls, currentIndex = 0, dataSaver = dataSaver, maxQueued = 2)
                }
            }
        }
        // Stage 1: only run validateSession concurrently when the JWT is still fresh (>60s left);
        // if expired/near-expiry, refresh/validate FIRST so wave1 never fires with a stale token.
        val tokenBeforeWave1 = KruzSupabaseClient.accessToken
        val canParallelValidate = !initialUid.isNullOrBlank() && KruzSupabaseClient.isAccessTokenFresh(60L)
        val dValid = if (canParallelValidate) {
            async { KruzSupabaseClient.validateSession(ctx) }
        } else {
            val freshValid = KruzSupabaseClient.validateSession(ctx)
            if (!freshValid) {
                activeSessionUid = null
                activeSessionToken = null
                authStage = "welcome"
                return@LaunchedEffect
            }
            async { true }
        }
        val uid = KruzSupabaseClient.currentUserId ?: initialUid
        activeSessionUid = uid
        activeSessionToken = KruzSupabaseClient.accessToken
        val myUid = uid
        if (!uid.isNullOrBlank()) {
            launch {
                KruzSupabaseClient.fetchMonetizationStatus().onSuccess {
                    monetizationStatus = parseMonetizationStatusJson(it)
                }
            }
            launch {
                KruzSupabaseClient.getMyModerationStatus().onSuccess { modObj ->
                    val rawAppeal = modObj.optJSONObject("latest_appeal")
                    val appealState = if (rawAppeal != null && rawAppeal.optString("id").isNotBlank()) {
                        KruzAccountAppealState(
                            id = rawAppeal.optString("id"),
                            appealType = KruzSupabaseClient.optClean(rawAppeal, "appeal_type") ?: "suspended",
                            message = KruzSupabaseClient.optClean(rawAppeal, "message").orEmpty(),
                            status = KruzSupabaseClient.optClean(rawAppeal, "status") ?: "pending",
                            reviewerNote = KruzSupabaseClient.optClean(rawAppeal, "reviewer_note").orEmpty(),
                            createdAt = KruzSupabaseClient.optClean(rawAppeal, "created_at").orEmpty(),
                        )
                    } else null
                    val rfArr = modObj.optJSONArray("restricted_features")
                    val rfList = buildList {
                        if (rfArr != null) for (ri in 0 until rfArr.length()) rfArr.optString(ri).takeIf { it.isNotBlank() }?.let { add(it) }
                    }
                    val modState = KruzAccountModerationState(
                        accountStatus = KruzSupabaseClient.resolveEffectiveAccountStatus(modObj),
                        isBanned = modObj.optBoolean("is_banned", false),
                        banReason = KruzSupabaseClient.optClean(modObj, "ban_reason").orEmpty(),
                        restrictionReason = KruzSupabaseClient.optClean(modObj, "restriction_reason").orEmpty(),
                        restrictedUntil = KruzSupabaseClient.optClean(modObj, "restricted_until"),
                        restrictedFeatures = rfList,
                        suspendedAt = KruzSupabaseClient.optClean(modObj, "suspended_at"),
                        latestAppeal = appealState,
                    )
                    ownerModeration = modState
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        KruzFastCache.saveModerationSnapshot(ctx, uid, JSONObject().put("moderation", modObj).put("ts", System.currentTimeMillis()))
                    }
                }
            }
        }
        val wave1 = coroutineScope {
            val dProf = async { runCatching { if (!uid.isNullOrBlank()) KruzSupabaseClient.fetchTable("profiles", "id=eq.$uid&limit=1") else org.json.JSONArray() }.getOrDefault(org.json.JSONArray()) }
            val dTx = async { runCatching { if (!uid.isNullOrBlank()) KruzSupabaseClient.fetchWalletTransactions(40) else org.json.JSONArray() }.getOrDefault(org.json.JSONArray()) }
            val dCalls = async { runCatching { if (!uid.isNullOrBlank()) KruzSupabaseClient.listMyCalls() else org.json.JSONArray() }.getOrDefault(org.json.JSONArray()) }
            val dMutuals = async { runCatching { if (!uid.isNullOrBlank()) KruzSupabaseClient.listMutualFriends() else org.json.JSONArray() }.getOrDefault(org.json.JSONArray()) }
            val dPosts = async { runCatching { KruzSupabaseClient.fetchTable("posts", "select=*,author:profiles!posts_author_id_fkey(*),space:audio_spaces!posts_space_id_fkey(*,host:profiles!audio_spaces_host_id_fkey(*))&status=eq.published&deleted_at=is.null&order=created_at.desc&limit=40") }.getOrDefault(org.json.JSONArray()) }
            val dReels = async { runCatching { KruzSupabaseClient.fetchTable("posts", "select=*,author:profiles!posts_author_id_fkey(*),space:audio_spaces!posts_space_id_fkey(*,host:profiles!audio_spaces_host_id_fkey(*))&kind=eq.reel&status=eq.published&deleted_at=is.null&order=created_at.desc&limit=25") }.getOrDefault(org.json.JSONArray()) }
            launch { if (!uid.isNullOrBlank()) runCatching { KruzSupabaseClient.fetchMyFollowingHandles() } }
            launch {
                if (!uid.isNullOrBlank() && !isRobolectric &&
                    com.kruz.app.data.KruzContactsManager.isContactsSyncEnabled(ctx) &&
                    com.kruz.app.data.KruzContactsManager.hasContactsPermission(ctx) &&
                    com.kruz.app.data.KruzContactsManager.shouldAutoSyncNow(ctx)
                ) {
                    runCatching {
                        val entries = com.kruz.app.data.KruzContactsManager.readDeviceContacts(ctx)
                        if (entries.isNotEmpty() && KruzSupabaseClient.syncUserContacts(entries).isSuccess) {
                            com.kruz.app.data.KruzContactsManager.markSyncedNow(ctx)
                        }
                    }
                }
            }
            launch {
                if (!uid.isNullOrBlank()) {
                    runCatching { KruzSupabaseClient.fetchMyRankingSignals() }.getOrNull()?.let { sig ->
                        rankingSignals = sig
                        if (sig.hiddenPostIds.isNotEmpty() || sig.blockedUserIds.isNotEmpty()) {
                            fun isExcluded(pid: String): Boolean =
                                pid in sig.hiddenPostIds || postAuthorIdMap[pid] in sig.blockedUserIds
                            posts = posts.filterNot { isExcluded(it.id) }
                            threads = threads.filterNot { isExcluded(it.id) }
                            reels = reels.filterNot { isExcluded(it.id) }
                        }
                        rankingEpoch += 1
                    }
                }
            }
            val dEng = async { runCatching { KruzSupabaseClient.fetchMyPostEngagements() }.getOrDefault(org.json.JSONArray()) }
            val dSv = async { runCatching { KruzSupabaseClient.fetchMySquadVotes() }.getOrDefault(org.json.JSONArray()) }
            val dPv = async { runCatching { KruzSupabaseClient.fetchMyPollVotes() }.getOrDefault(org.json.JSONArray()) }
            val dCEng = async { runCatching { KruzSupabaseClient.fetchMyCommentEngagements() }.getOrDefault(org.json.JSONArray()) }
            val dBc = async { runCatching { KruzSupabaseClient.listBookmarkedComments(60) }.getOrDefault(org.json.JSONArray()) }
            val dSt = async { runCatching { KruzSupabaseClient.fetchActiveStories() }.getOrDefault(org.json.JSONArray()) }
            val dStViews = async { runCatching { KruzSupabaseClient.fetchMyStoryViews() }.getOrDefault(org.json.JSONArray()) }
            val dComms = async { runCatching { KruzSupabaseClient.fetchCommunities(60) }.getOrDefault(org.json.JSONArray()) }
            val dJoined = async { runCatching { KruzSupabaseClient.fetchJoinedCommunitySlugs() }.getOrDefault(emptySet()) }
            val dCommRoles = async { runCatching { if (!uid.isNullOrBlank()) KruzSupabaseClient.fetchJoinedCommunityRoles() else emptyMap() }.getOrDefault(emptyMap()) }
            val dSpaces = async { runCatching { KruzSupabaseClient.fetchSpaces(40) }.getOrDefault(org.json.JSONArray()) }
            val dSpaceReminders = async { runCatching { if (!uid.isNullOrBlank()) KruzSupabaseClient.fetchMySpaceReminderIds() else emptySet() }.getOrDefault(emptySet()) }
            val dNotifs = async { runCatching { if (!uid.isNullOrBlank()) KruzSupabaseClient.fetchNotifications(60) else org.json.JSONArray() }.getOrDefault(org.json.JSONArray()) }
            val dEmail = async { runCatching { if (!uid.isNullOrBlank()) KruzSupabaseClient.fetchCurrentAuthEmail(ctx) else null }.getOrNull() }
            HydrationWave1(
                profJson = dProf.await(),
                txJson = dTx.await(),
                callsJson = dCalls.await(),
                mutualsJson = dMutuals.await(),
                postsJson = dPosts.await(),
                reelsJson = dReels.await(),
                myEngJson = dEng.await(),
                svJson = dSv.await(),
                pvJson = dPv.await(),
                myCEngJson = dCEng.await(),
                bcJson = dBc.await(),
                stJson = dSt.await(),
                myStoryViewsJson = dStViews.await(),
                commJson = dComms.await(),
                joinedSlugSet = dJoined.await(),
                commRoles = dCommRoles.await(),
                spacesJson = dSpaces.await(),
                spaceReminders = dSpaceReminders.await(),
                notifsJson = dNotifs.await(),
                authEmail = dEmail.await(),
            )
        }
        val valid = dValid.await()
        if (!valid) {
            activeSessionUid = null
            activeSessionToken = null
            authStage = "welcome"
            return@LaunchedEffect
        }
        if (canParallelValidate && KruzSupabaseClient.accessToken != tokenBeforeWave1) {
            feedRefreshNonce += 1
            return@LaunchedEffect
        }
        activeSessionUid = KruzSupabaseClient.currentUserId
        activeSessionToken = KruzSupabaseClient.accessToken
        com.kruz.app.push.KruzFirebaseMessagingService.trySyncFcmToken(ctx)
        val profJson = wave1.profJson
        val txJson = wave1.txJson
        val callsJson = wave1.callsJson
        val mutualsJson = wave1.mutualsJson
        val postsJson = org.json.JSONArray().also { merged ->
            val seenIds = mutableSetOf<String>()
            for (i in 0 until wave1.postsJson.length()) {
                val obj = wave1.postsJson.optJSONObject(i) ?: continue
                val pid = obj.optString("id")
                if (pid.isBlank() || seenIds.add(pid)) merged.put(obj)
            }
            for (i in 0 until wave1.reelsJson.length()) {
                val obj = wave1.reelsJson.optJSONObject(i) ?: continue
                val pid = obj.optString("id")
                if (pid.isNotBlank() && seenIds.add(pid)) merged.put(obj)
            }
        }
        if (!uid.isNullOrBlank()) {
            val topReelUrls = org.json.JSONArray()
            for (i in 0 until wave1.reelsJson.length()) {
                if (topReelUrls.length() >= 3) break
                val r = wave1.reelsJson.optJSONObject(i) ?: continue
                val mediaArr = r.optJSONArray("media_json")
                var foundUrl = ""
                if (mediaArr != null) {
                    for (m in 0 until mediaArr.length()) {
                        val mo = mediaArr.optJSONObject(m) ?: continue
                        val u = KruzSupabaseClient.optClean(mo, "url") ?: continue
                        val isVid = mo.optString("type") == "video" ||
                            Regex("\\.(mp4|mov|webm|mkv|m4v)(\\?|$)", RegexOption.IGNORE_CASE).containsMatchIn(u)
                        if (isVid && u.startsWith("http")) {
                            foundUrl = u
                            break
                        }
                    }
                }
                if (foundUrl.isBlank()) {
                    val mediaLegacy = r.optJSONArray("media_urls")
                    val candidate = if (mediaLegacy != null && mediaLegacy.length() > 0) mediaLegacy.optString(0)
                        else KruzSupabaseClient.optClean(r, "media_url").orEmpty()
                    if (candidate.startsWith("http")) foundUrl = candidate
                }
                if (foundUrl.isNotBlank()) topReelUrls.put(foundUrl)
            }
            if (topReelUrls.length() > 0) {
                launch(kotlinx.coroutines.Dispatchers.IO) {
                    KruzFastCache.saveFeedSnapshot(ctx, uid, JSONObject().put("reel_urls", topReelUrls).put("ts", System.currentTimeMillis()))
                }
                val warmUrls = buildList {
                    for (i in 0 until minOf(2, topReelUrls.length())) add(topReelUrls.optString(i))
                }
                com.kruz.app.ui.components.KruzVideoDiskCache.prefetchPrioritized(ctx, warmUrls, currentIndex = 0, dataSaver = dataSaver, maxQueued = 2)
            }
        }
        val myEngJson = wave1.myEngJson
        val svJson = wave1.svJson
        val pvJson = wave1.pvJson
        val myCEngJson = wave1.myCEngJson
        val bcJson = wave1.bcJson
        val stJson = wave1.stJson
        val myStoryViewsJson = wave1.myStoryViewsJson
        val commJson = wave1.commJson
        val joinedSlugSet = wave1.joinedSlugSet
        val joinedLowerSet = joinedSlugSet.map { it.lowercase() }.toSet()
        val commRoles = wave1.commRoles
        val spacesJson = wave1.spacesJson
        val spaceReminderSet = wave1.spaceReminders
        spaces = buildList {
            for (si in 0 until spacesJson.length()) {
                spacesJson.optJSONObject(si)?.let { add(parseSpaceItem(it, spaceReminderSet)) }
            }
        }
        val notifsJson = wave1.notifsJson
        userEmail = wave1.authEmail.orEmpty()
        if (!uid.isNullOrBlank()) {
            val parsedNotifs = parseNotificationRows(notifsJson)
            notifications = parsedNotifs
            lastNotifId = parsedNotifs.firstOrNull()?.id
        }

        if (!uid.isNullOrBlank()) {
            profJson.optJSONObject(0)?.let { row ->
                KruzSupabaseClient.saveCachedProfile(ctx, row)
                userName = (KruzSupabaseClient.optClean(row, "display_name") ?: userName).take(50)
                selfHandle = KruzSupabaseClient.optClean(row, "handle") ?: selfHandle
                profileHandle = selfHandle
                campus = KruzSupabaseClient.optClean(row, "campus") ?: campus
                userBio = KruzSupabaseClient.optClean(row, "bio").orEmpty()
                userDept = KruzSupabaseClient.optClean(row, "department").orEmpty()
                userLevel = KruzSupabaseClient.optClean(row, "academic_level").orEmpty()
                userLocation = KruzSupabaseClient.optClean(row, "location").orEmpty()
                userWebsite = KruzSupabaseClient.optClean(row, "website").orEmpty()
                // Assign directly without falling back to previous account's banner/avatar!
                userAvatarUrl = KruzSupabaseClient.optClean(row, "avatar_url")
                userBannerUrl = KruzSupabaseClient.optClean(row, "banner_url")
                userAffiliatedOrg = KruzSupabaseClient.optClean(row, "affiliated_org")
                userAffiliatedOrgAvatarUrl = KruzSupabaseClient.optClean(row, "affiliated_org_avatar_url")
                userJoinedDate = fmtIsoDayMonthYear(KruzSupabaseClient.optClean(row, "created_at")).ifBlank { userJoinedDate }
                userVerifiedSince = fmtIsoDayMonthYear(KruzSupabaseClient.optClean(row, "verified_since")).ifBlank { userVerifiedSince }
                pinnedPostId = KruzSupabaseClient.optClean(row, "pinned_post_id")
                val tierRaw = KruzSupabaseClient.optClean(row, "account_tier") ?: "free"
                subscriptionTier = SubscriptionTier.values().firstOrNull { it.name.equals(tierRaw, ignoreCase = true) } ?: SubscriptionTier.FREE
                isSquareAvatar = subscriptionTier.isOrg && KruzSupabaseClient.optClean(row, "avatar_shape") == "square"
                row.optJSONObject("notification_preferences")?.let { np ->
                    notifPrefs = NotificationPrefs.fromJson(np)
                }
                row.optJSONObject("ai_preferences")?.let { ap ->
                    aiSwitches = aiSwitches.map { sw ->
                        if (ap.has(sw.key) && !ap.isNull(sw.key)) sw.copy(enabled = ap.optBoolean(sw.key, sw.enabled)) else sw
                    }
                }
                if (row.has("data_saver") && !row.isNull("data_saver")) {
                    dataSaver = row.optBoolean("data_saver", dataSaver)
                }
                if (!hasSavedDeviceTheme(ctx) && accountSwitchNonce == 0) {
                    when (KruzSupabaseClient.optClean(row, "theme_mode")?.lowercase()) {
                        "dark" -> themeMode = KruzThemeMode.DARK
                        "oled" -> themeMode = KruzThemeMode.OLED
                        "light" -> themeMode = KruzThemeMode.LIGHT
                    }
                }
                followingCount = row.optInt("following_count", 0)
                followersCount = row.optInt("followers_count", 0)
                karmaCount = if (row.has("karma_score") && !row.isNull("karma_score")) row.optInt("karma_score", 0) else row.optInt("karma_count", 0)
                kzBalance = row.optDouble("kz_balance", 0.0)
                lifetimeEarnedKz = row.optDouble("lifetime_earned_kz", 0.0)
                streakCount = row.optInt("streak_count", 0)
                val todayUtc = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
                    timeZone = java.util.TimeZone.getTimeZone("UTC")
                }.format(java.util.Date())
                claimedToday = KruzSupabaseClient.optClean(row, "last_daily_claim_date")?.take(10) == todayUtc
                KruzSupabaseClient.upsertSavedAccount(
                    ctx,
                    displayName = userName,
                    handle = selfHandle,
                    avatarUrl = userAvatarUrl,
                    accountTier = tierRaw,
                    avatarShape = KruzSupabaseClient.optClean(row, "avatar_shape") ?: if (isSquareAvatar) "square" else "circle",
                    affiliatedOrg = userAffiliatedOrg ?: "",
                    affiliatedOrgAvatarUrl = userAffiliatedOrgAvatarUrl ?: "",
                )
                savedAccounts = KruzSupabaseClient.listSavedAccounts(ctx)
            }
            walletTxs = buildList {
                for (ti in 0 until txJson.length()) {
                    val t = txJson.optJSONObject(ti) ?: continue
                    add(
                        WalletTransactionItem(
                            id = t.optString("id"),
                            title = t.optString("title"),
                            subtitle = t.optString("subtitle"),
                            amountKz = t.optDouble("amount_kz", 0.0),
                            category = t.optString("category", "claims"),
                            timeAgo = fmtRelativeTime(KruzSupabaseClient.optClean(t, "created_at")),
                        ),
                    )
                }
            }
            myCalls = parseCallRecords(callsJson)
            mutualFriends = parseMutualFriends(mutualsJson)
        }

        // Build communities BEFORE squad threads so communityAvatarUrl attaches immediately
        val loadedComms = mutableListOf<CommunityItem>()
        for (i in 0 until commJson.length()) {
            val c = commJson.optJSONObject(i) ?: continue
            val slug = c.optString("slug")
            if (slug.isBlank()) continue
            val rArr = c.optJSONArray("rules")
            val rList = buildList {
                if (rArr != null) for (ri in 0 until rArr.length()) rArr.optString(ri).takeIf { it.isNotBlank() }?.let { add(it) }
            }
            val creator = KruzSupabaseClient.optClean(c, "creator_id")
            val myRole = commRoles[slug.lowercase()]
            loadedComms.add(
                CommunityItem(
                    slug = slug,
                    name = KruzSupabaseClient.optClean(c, "name") ?: slug.removePrefix("k/"),
                    description = KruzSupabaseClient.optClean(c, "description").orEmpty(),
                    rules = rList,
                    campus = KruzSupabaseClient.optClean(c, "campus") ?: "ALL",
                    accentHex = runCatching { android.graphics.Color.parseColor(KruzSupabaseClient.optClean(c, "accent_color") ?: "#FF4F04").toLong() and 0xFFFFFFFFL }.getOrDefault(0xFFFF4F04),
                    avatarUrl = KruzSupabaseClient.optClean(c, "icon_url"),
                    bannerUrl = KruzSupabaseClient.optClean(c, "banner_url"),
                    creatorId = creator,
                    membersCount = c.optInt("members_count", 0),
                    joined = joinedSlugSet.contains(slug),
                    isAdmin = (creator != null && creator == myUid) || (myRole in setOf("owner", "admin", "mod")),
                    isPrivate = c.optBoolean("is_private", false),
                    requirePostFlair = c.optBoolean("require_post_flair", false),
                ),
            )
        }
        communities = loadedComms
        val commIconMap = loadedComms.associate { it.slug.lowercase() to it.avatarUrl }

        val myLikedPosts = mutableSetOf<String>()
        val myRepostedPosts = mutableSetOf<String>()
        val myBookmarkedPosts = mutableSetOf<String>()
        val myReelNotes = mutableMapOf<String, String>()
        for (ei in 0 until myEngJson.length()) {
            val e = myEngJson.optJSONObject(ei) ?: continue
            val pid = e.optString("post_id")
            when (e.optString("kind")) {
                "like" -> myLikedPosts.add(pid)
                "repost" -> {
                    myRepostedPosts.add(pid)
                    myReelNotes[pid] = KruzSupabaseClient.optClean(e, "note").orEmpty()
                }
                "bookmark" -> myBookmarkedPosts.add(pid)
            }
        }
        repostedReelNotes = myReelNotes

        val mySquadVotes = mutableMapOf<String, Int>()
        for (si in 0 until svJson.length()) {
            val s = svJson.optJSONObject(si) ?: continue
            mySquadVotes[s.optString("post_id")] = s.optInt("vote", 0)
        }
        val myPollVotes = mutableMapOf<String, String>()
        for (pi in 0 until pvJson.length()) {
            val p = pvJson.optJSONObject(pi) ?: continue
            val optId = KruzSupabaseClient.optClean(p, "option_id") ?: continue
            myPollVotes[p.optString("post_id")] = optId
        }
        val myLikedComments = mutableSetOf<String>()
        val myRepostedComments = mutableSetOf<String>()
        val myBookmarkedCommentIds = mutableSetOf<String>()
        for (ci in 0 until myCEngJson.length()) {
            val ce = myCEngJson.optJSONObject(ci) ?: continue
            val cid = ce.optString("comment_id")
            when (ce.optString("kind")) {
                "like" -> myLikedComments.add(cid)
                "repost" -> myRepostedComments.add(cid)
                "bookmark" -> myBookmarkedCommentIds.add(cid)
            }
        }

        val allPostIds = mutableListOf<String>()
        val rawPostsById = mutableMapOf<String, org.json.JSONObject>()
        val missingQuotedPostIds = mutableSetOf<String>()
        val missingQuotedCommentIds = mutableSetOf<String>()
        for (i in 0 until postsJson.length()) {
            val r = postsJson.optJSONObject(i) ?: continue
            val id = r.optString("id")
            if (id.isNotBlank()) {
                allPostIds.add(id)
                rawPostsById[id] = r
            }
        }
        val quotesCountByPostId = mutableMapOf<String, Int>()
        val missingThreadRootIds = linkedSetOf<String>()
        val pulseRootIds = linkedSetOf<String>()
        for (i in 0 until postsJson.length()) {
            val r = postsJson.optJSONObject(i) ?: continue
            val rowKind = KruzSupabaseClient.optClean(r, "kind")?.lowercase() ?: "pulse"
            if (rowKind == "pulse") {
                val tRoot = KruzSupabaseClient.optClean(r, "thread_root_id")
                val pParent = KruzSupabaseClient.optClean(r, "parent_post_id")
                when {
                    !tRoot.isNullOrBlank() -> {
                        if (tRoot !in rawPostsById) missingThreadRootIds.add(tRoot)
                        pulseRootIds.add(tRoot)
                    }
                    !pParent.isNullOrBlank() -> {
                        if (pParent !in rawPostsById) missingThreadRootIds.add(pParent)
                        pulseRootIds.add(pParent)
                    }
                    else -> r.optString("id").takeIf { it.isNotBlank() }?.let { pulseRootIds.add(it) }
                }
            }
            KruzSupabaseClient.optClean(r, "quoted_post_id")?.let { qpid ->
                quotesCountByPostId[qpid] = (quotesCountByPostId[qpid] ?: 0) + 1
                if (qpid !in rawPostsById) missingQuotedPostIds.add(qpid)
            }
            KruzSupabaseClient.optClean(r, "quoted_comment_id")?.let { missingQuotedCommentIds.add(it) }
        }
        missingQuotedPostIds.addAll(missingThreadRootIds)

        // Wave 2 parallel fetches: thread children, missing quoted/root posts, missing quoted comments
        val (threadChildrenWave2, qpArrWave2, qcArrWave2) = coroutineScope {
            val dChildren = async { runCatching { if (pulseRootIds.isNotEmpty()) KruzSupabaseClient.fetchThreadChildren(pulseRootIds.toList()) else org.json.JSONArray() }.getOrDefault(org.json.JSONArray()) }
            val dQp = async { runCatching { if (missingQuotedPostIds.isNotEmpty()) KruzSupabaseClient.fetchPostsByIds(missingQuotedPostIds.toList()) else org.json.JSONArray() }.getOrDefault(org.json.JSONArray()) }
            val dQc = async { runCatching { if (missingQuotedCommentIds.isNotEmpty()) KruzSupabaseClient.fetchCommentsByIds(missingQuotedCommentIds.toList()) else org.json.JSONArray() }.getOrDefault(org.json.JSONArray()) }
            Triple(dChildren.await(), dQp.await(), dQc.await())
        }
        val mergedPostsList = mutableListOf<org.json.JSONObject>()
        for (i in 0 until postsJson.length()) {
            postsJson.optJSONObject(i)?.let { mergedPostsList.add(it) }
        }
        val existingPostIds = allPostIds.toMutableSet()
        for (qi in 0 until qpArrWave2.length()) {
            val qr = qpArrWave2.optJSONObject(qi) ?: continue
            val qid = qr.optString("id")
            if (qid.isNotBlank()) {
                rawPostsById[qid] = qr
                if (qid in missingThreadRootIds && existingPostIds.add(qid)) {
                    mergedPostsList.add(qr)
                }
            }
        }
        for (ti in 0 until threadChildrenWave2.length()) {
            val tr = threadChildrenWave2.optJSONObject(ti) ?: continue
            val tid = tr.optString("id")
            if (tid.isNotBlank()) {
                rawPostsById[tid] = tr
                if (existingPostIds.add(tid)) mergedPostsList.add(tr)
            }
        }
        val cArrWave2 = runCatching {
            if (existingPostIds.isNotEmpty()) KruzSupabaseClient.fetchCommentsForPosts(existingPostIds.toList()) else org.json.JSONArray()
        }.getOrDefault(org.json.JSONArray())
        val quotedCommentsById = mutableMapOf<String, org.json.JSONObject>()
        for (qi in 0 until qcArrWave2.length()) {
            val qr = qcArrWave2.optJSONObject(qi) ?: continue
            val qid = qr.optString("id")
            if (qid.isNotBlank()) quotedCommentsById[qid] = qr
        }

        val commentsByPost = run {
            val grouped = mutableMapOf<String, MutableList<org.json.JSONObject>>()
            for (ci in 0 until cArrWave2.length()) {
                val co = cArrWave2.optJSONObject(ci) ?: continue
                val pid = co.optString("post_id")
                if (pid.isNotBlank()) grouped.getOrPut(pid) { mutableListOf() }.add(co)
            }
            grouped
        }

        fun buildQuoteSnapFromPost(qr: org.json.JSONObject): QuotedPostSnapshot {
            val qa = qr.optJSONObject("author")
            val qHandle = qa?.let { KruzSupabaseClient.optClean(it, "handle") } ?: "kruz_user"
            val qName = qa?.let { KruzSupabaseClient.optClean(it, "display_name") ?: qHandle } ?: qHandle
            val qTier = parseTier(qa?.let { KruzSupabaseClient.optClean(it, "account_tier") })
            val qMediaArr = qr.optJSONArray("media_json")
            val qMedia = buildList {
                if (qMediaArr != null) {
                    for (m in 0 until qMediaArr.length()) {
                        val mo = qMediaArr.optJSONObject(m) ?: continue
                        val u = KruzSupabaseClient.optClean(mo, "url") ?: continue
                        val thumb = KruzSupabaseClient.optClean(mo, "thumbnail_url")
                            ?: KruzSupabaseClient.optClean(mo, "poster_url")
                            ?: KruzSupabaseClient.optClean(mo, "cover_url")
                        val isVid = mo.optString("type") == "video" || Regex("\\.(mp4|mov|webm|mkv|m4v)(\\?|$)", RegexOption.IGNORE_CASE).containsMatchIn(u)
                        add(PostMediaItem(url = u, isVideo = isVid, thumbnailUrl = thumb))
                    }
                }
            }
            val qDeleted = !KruzSupabaseClient.optClean(qr, "deleted_at").isNullOrBlank()
            val qDeletedReason = KruzSupabaseClient.optClean(qr, "deleted_reason")
            val qSuspended = KruzSupabaseClient.resolveEffectiveAccountStatus(qa) == "suspended"
            return QuotedPostSnapshot(
                id = qr.optString("id"),
                authorName = if (qDeleted) "Deleted post" else if (qSuspended) "Suspended account" else qName,
                handle = if (qDeleted) "" else qHandle,
                campus = KruzSupabaseClient.optClean(qr, "campus") ?: campus,
                initials = qName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "K" },
                accentHex = 0xFF2E323B,
                avatarUrl = if (qDeleted || qSuspended) null else qa?.let { KruzSupabaseClient.optClean(it, "avatar_url") },
                isSquareAvatar = !qDeleted && !qSuspended && qTier.isOrg && qa?.let { KruzSupabaseClient.optClean(it, "avatar_shape") } == "square",
                verified = !qDeleted && !qSuspended && qTier != SubscriptionTier.FREE,
                isGov = !qDeleted && !qSuspended && qTier.isGov,
                affiliatedOrg = if (qDeleted || qSuspended) null else qa?.let { KruzSupabaseClient.optClean(it, "affiliated_org") },
                affiliatedOrgAvatarUrl = if (qDeleted || qSuspended) null else qa?.let { KruzSupabaseClient.optClean(it, "affiliated_org_avatar_url") },
                timeAgo = if (qDeleted) "" else fmtRelativeTime(KruzSupabaseClient.optClean(qr, "created_at")),
                body = if (qDeleted || qSuspended) "" else (KruzSupabaseClient.optClean(qr, "body") ?: ""),
                mediaItems = if (qDeleted || qSuspended) emptyList() else qMedia,
                space = if (qDeleted || qSuspended) null else qr.optJSONObject("space")?.let { parseSpaceItem(it, spaceReminderSet) },
                authorSuspended = qSuspended,
                isDeleted = qDeleted,
                deletedReason = qDeletedReason,
            )
        }

        fun buildQuoteSnapFromComment(qc: org.json.JSONObject): QuotedPostSnapshot {
            val qa = qc.optJSONObject("author")
            val qHandle = qa?.let { KruzSupabaseClient.optClean(it, "handle") } ?: "kruz_user"
            val qName = qa?.let { KruzSupabaseClient.optClean(it, "display_name") ?: qHandle } ?: qHandle
            val qTier = parseTier(qa?.let { KruzSupabaseClient.optClean(it, "account_tier") })
            val mediaUrl = KruzSupabaseClient.optClean(qc, "media_url")
            val postObj = qc.optJSONObject("post")
            val parentKind = postObj?.let { KruzSupabaseClient.optClean(it, "kind") }?.lowercase()
            val parentSlug = postObj?.let { KruzSupabaseClient.optClean(it, "community_slug") }
            return QuotedPostSnapshot(
                id = qc.optString("id"),
                authorName = qName,
                handle = qHandle,
                campus = campus,
                initials = qName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "K" },
                accentHex = 0xFF2E323B,
                avatarUrl = qa?.let { KruzSupabaseClient.optClean(it, "avatar_url") },
                isSquareAvatar = qTier.isOrg && qa?.let { KruzSupabaseClient.optClean(it, "avatar_shape") } == "square",
                verified = qTier != SubscriptionTier.FREE,
                isGov = qTier.isGov,
                affiliatedOrg = qa?.let { KruzSupabaseClient.optClean(it, "affiliated_org") },
                affiliatedOrgAvatarUrl = qa?.let { KruzSupabaseClient.optClean(it, "affiliated_org_avatar_url") },
                timeAgo = fmtRelativeTime(KruzSupabaseClient.optClean(qc, "created_at")),
                body = KruzSupabaseClient.optClean(qc, "body") ?: "",
                mediaItems = mediaUrl?.let { listOf(PostMediaItem(url = it)) } ?: emptyList(),
                isComment = true,
                parentPostId = KruzSupabaseClient.optClean(qc, "post_id"),
                parentPostKind = parentKind,
                parentCommunitySlug = parentSlug,
            )
        }

        val loadedPulse = mutableListOf<PulsePostItem>()
        val loadedSquad = mutableListOf<SquadThreadItem>()
        val loadedReels = mutableListOf<ReelCardItem>()
        for (r in mergedPostsList) {
            val postId = r.optString("id")
            val postAuthorIdRaw = KruzSupabaseClient.optClean(r, "author_id").orEmpty()
            val rowStatus = (KruzSupabaseClient.optClean(r, "status") ?: "published").lowercase()
            val rowDeleted = !KruzSupabaseClient.optClean(r, "deleted_at").isNullOrBlank()
            if (rowDeleted || rowStatus != "published") continue
            if (postId.isNotBlank() && postAuthorIdRaw.isNotBlank()) {
                postAuthorIdMap[postId] = postAuthorIdRaw
            }
            if (postId in rankingSignals.hiddenPostIds || postAuthorIdRaw in rankingSignals.blockedUserIds) continue
            val a = r.optJSONObject("author")
            if (a != null && KruzSupabaseClient.resolveEffectiveAccountStatus(a) == "suspended") continue
            val aName = (a?.let { KruzSupabaseClient.optClean(it, "display_name") ?: KruzSupabaseClient.optClean(it, "handle") }) ?: "Kruz User"
            val aHandle = (a?.let { KruzSupabaseClient.optClean(it, "handle") }) ?: "kruz_user"
            if (a != null && aHandle.isNotBlank()) KruzFastCache.putProfileIfAbsent(aHandle, a)
            val aTier = parseTier(a?.let { KruzSupabaseClient.optClean(it, "account_tier") })
            val aInit = aName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "K" }
            val aAvatarUrl = a?.let { KruzSupabaseClient.optClean(it, "avatar_url") }
            val aIsSquare = aTier.isOrg && a?.let { KruzSupabaseClient.optClean(it, "avatar_shape") } == "square"
            val aAffil = a?.let { KruzSupabaseClient.optClean(it, "affiliated_org") }
            val aAffilAvatar = a?.let { KruzSupabaseClient.optClean(it, "affiliated_org_avatar_url") }
            val mediaArr = r.optJSONArray("media_json")
            val mediaList = mutableListOf<PostMediaItem>()
            var reelVideoUrl: String? = null
            var reelThumbUrl: String? = null
            if (mediaArr != null) {
                for (m in 0 until mediaArr.length()) {
                    val mo = mediaArr.optJSONObject(m) ?: continue
                    val u = KruzSupabaseClient.optClean(mo, "url")
                    val thumb = KruzSupabaseClient.optClean(mo, "thumbnail_url")
                        ?: KruzSupabaseClient.optClean(mo, "poster_url")
                        ?: KruzSupabaseClient.optClean(mo, "cover_url")
                    val isVid = mo.optString("type") == "video" || (u != null && Regex("\\.(mp4|mov|webm|mkv|m4v)(\\?|$)", RegexOption.IGNORE_CASE).containsMatchIn(u))
                    if (u != null) {
                        mediaList.add(PostMediaItem(url = u, isVideo = isVid, thumbnailUrl = thumb))
                        if (isVid && reelVideoUrl == null) reelVideoUrl = u
                        if (!thumb.isNullOrBlank() && reelThumbUrl == null) reelThumbUrl = thumb
                    }
                }
            }
            val rawComments = commentsByPost[postId].orEmpty()
            val rawCreated = KruzSupabaseClient.optClean(r, "created_at")
            when (r.optString("kind")) {
                "pulse" -> {
                    val replyList = assemblePulseReplyTree(
                        rawComments.map { co ->
                            val ca = co.optJSONObject("author")
                            val cId = co.optString("id")
                            val cAnon = co.optBoolean("anonymous_mask", false)
                            val cAuthorId = KruzSupabaseClient.optClean(co, "author_id").orEmpty()
                            val myUid = KruzSupabaseClient.currentUserId.orEmpty()
                            val cHandle = if (cAnon) "anonymous" else (ca?.let { KruzSupabaseClient.optClean(it, "handle") } ?: "kruz_user")
                            val cName = if (cAnon) "Anonymous" else (ca?.let { KruzSupabaseClient.optClean(it, "display_name") ?: cHandle } ?: cHandle)
                            val cTier = if (cAnon) SubscriptionTier.FREE else parseTier(ca?.let { KruzSupabaseClient.optClean(it, "account_tier") })
                            val cMedia = KruzSupabaseClient.optClean(co, "media_url")
                            val item = PulseReplyItem(
                                id = cId,
                                authorId = if (!cAnon || (myUid.isNotBlank() && cAuthorId == myUid)) cAuthorId else "",
                                authorName = cName,
                                handle = cHandle,
                                initials = if (cAnon) "?" else cName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "K" },
                                accentHex = if (cAnon) 0xFF2C2C32 else 0xFF2E323B,
                                avatarUrl = if (cAnon) null else ca?.let { KruzSupabaseClient.optClean(it, "avatar_url") },
                                isSquareAvatar = !cAnon && cTier.isOrg && ca?.let { KruzSupabaseClient.optClean(it, "avatar_shape") } == "square",
                                verified = !cAnon && cTier != SubscriptionTier.FREE,
                                isGov = !cAnon && cTier.isGov,
                                affiliatedOrg = if (cAnon) null else ca?.let { KruzSupabaseClient.optClean(it, "affiliated_org") },
                                affiliatedOrgAvatarUrl = if (cAnon) null else ca?.let { KruzSupabaseClient.optClean(it, "affiliated_org_avatar_url") },
                                timeAgo = fmtRelativeTime(KruzSupabaseClient.optClean(co, "created_at")),
                                body = KruzSupabaseClient.optClean(co, "body") ?: "",
                                linkPreview = com.kruz.app.ui.components.KruzLinkPreview.fromJson(co.optJSONObject("link_preview_json")),
                                likes = co.optInt("likes_count", 0),
                                liked = cId in myLikedComments,
                                reposts = co.optInt("reposts_count", 0),
                                reposted = cId in myRepostedComments,
                                quotes = co.optInt("quotes_count", 0),
                                bookmarks = co.optInt("bookmarks_count", 0),
                                bookmarked = cId in myBookmarkedCommentIds,
                                mediaItems = cMedia?.let { listOf(PostMediaItem(url = it)) } ?: emptyList(),
                                anonymousMask = cAnon,
                            )
                            KruzSupabaseClient.optClean(co, "parent_comment_id") to item
                        },
                    )
                    val pollObj = r.optJSONObject("poll_json")
                    val hydratedPoll = pollObj?.optJSONArray("options")?.let { opts ->
                        val builtOpts = buildList {
                            for (oi in 0 until opts.length()) {
                                val oo = opts.optJSONObject(oi) ?: continue
                                add(PollOptionData(KruzSupabaseClient.optClean(oo, "id") ?: "opt-$oi", KruzSupabaseClient.optClean(oo, "label") ?: "", oo.optInt("votes", 0)))
                            }
                        }
                        if (builtOpts.size >= 2) {
                            PollData(
                                totalVotes = pollObj.optInt("total_votes", builtOpts.sumOf { it.votes }),
                                endsIn = KruzSupabaseClient.optClean(pollObj, "ends_in") ?: "24h left",
                                options = builtOpts,
                                userVotedId = myPollVotes[postId],
                            )
                        } else null
                    }
                    val quotedPostObj = KruzSupabaseClient.optClean(r, "quoted_post_id")?.let { rawPostsById[it] }
                    val quotedCommentObj = KruzSupabaseClient.optClean(r, "quoted_comment_id")?.let { quotedCommentsById[it] }
                    val hydratedQuote = when {
                        quotedCommentObj != null -> buildQuoteSnapFromComment(quotedCommentObj)
                        quotedPostObj != null -> buildQuoteSnapFromPost(quotedPostObj)
                        else -> null
                    }
                    loadedPulse.add(
                        PulsePostItem(
                            id = postId,
                            authorName = aName,
                            handle = aHandle,
                            campus = KruzSupabaseClient.optClean(r, "campus") ?: campus,
                            initials = aInit,
                            accentHex = 0xFF2E323B,
                            avatarUrl = aAvatarUrl,
                            isSquareAvatar = aIsSquare,
                            verified = aTier != SubscriptionTier.FREE,
                            isGov = aTier.isGov,
                            affiliatedOrg = aAffil,
                            affiliatedOrgAvatarUrl = aAffilAvatar,
                            timeAgo = fmtRelativeTime(rawCreated),
                            createdAtIso = rawCreated.orEmpty(),
                            timestampFull = run {
                                val rawTs = rawCreated.orEmpty()
                                runCatching {
                                    val parser = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply {
                                        timeZone = java.util.TimeZone.getTimeZone("UTC")
                                    }
                                    val d = parser.parse(rawTs.take(19))
                                    if (d != null) java.text.SimpleDateFormat("MMM d, yyyy · h:mm a", java.util.Locale.US).format(d) else "Just now"
                                }.getOrDefault("Just now")
                            },
                            body = KruzSupabaseClient.optClean(r, "body") ?: "",
                            mediaItems = mediaList,
                            linkPreview = com.kruz.app.ui.components.KruzLinkPreview.fromJson(r.optJSONObject("link_preview_json")),
                            poll = hydratedPoll,
                            quotedPost = hydratedQuote,
                            space = r.optJSONObject("space")?.let { parseSpaceItem(it, spaceReminderSet) },
                            views = r.optInt("views_count", 0),
                            likes = r.optInt("likes_count", 0),
                            liked = postId in myLikedPosts,
                            reposts = r.optInt("reposts_count", 0),
                            reposted = postId in myRepostedPosts,
                            quotes = quotesCountByPostId[postId] ?: 0,
                            bookmarks = r.optInt("bookmarks_count", 0),
                            bookmarked = postId in myBookmarkedPosts,
                            replies = replyList,
                            parentPostId = KruzSupabaseClient.optClean(r, "parent_post_id"),
                            threadRootId = KruzSupabaseClient.optClean(r, "thread_root_id"),
                            threadPosition = r.optInt("thread_position", 0),
                            topic = KruzSupabaseClient.optClean(r, "topic"),
                            avgDwellMs = r.optInt("avg_dwell_ms", 0),
                            watchCompletions = r.optInt("watch_completions_count", 0),
                            rewatches = r.optInt("rewatches_count", 0),
                            skips = r.optInt("skips_count", 0),
                            editedAt = KruzSupabaseClient.optClean(r, "edited_at"),
                            editCount = r.optInt("edit_count", 0),
                        ),
                    )
                }
                "squad" -> {
                    val isAnonPost = r.optBoolean("anonymous_mask")
                    val slugRaw = KruzSupabaseClient.optClean(r, "community_slug") ?: "k/general"
                    val slugKey = if (slugRaw.startsWith("k/", ignoreCase = true)) slugRaw.lowercase() else "k/${slugRaw.lowercase()}"
                    val commIcon = commIconMap[slugKey] ?: commIconMap[slugRaw.lowercase()]
                    val postAuthorId = KruzSupabaseClient.optClean(r, "author_id").orEmpty()
                    val sqComments = assembleSquadCommentTree(
                        rawComments.map { co ->
                            val ca = co.optJSONObject("author")
                            val cId = co.optString("id")
                            val cAuthorId = KruzSupabaseClient.optClean(co, "author_id").orEmpty()
                            val cAnon = co.optBoolean("anonymous_mask", false)
                            val myUid = KruzSupabaseClient.currentUserId.orEmpty()
                            val cHandle = if (cAnon) "Anonymous" else (ca?.let { KruzSupabaseClient.optClean(it, "handle") } ?: "kruz_user")
                            val cTier = if (cAnon) SubscriptionTier.FREE else parseTier(ca?.let { KruzSupabaseClient.optClean(it, "account_tier") })
                            val item = SquadCommentItem(
                                id = cId,
                                authorId = if (!cAnon || (myUid.isNotBlank() && cAuthorId == myUid)) cAuthorId else "",
                                author = cHandle,
                                authorAvatarUrl = if (cAnon) null else ca?.let { KruzSupabaseClient.optClean(it, "avatar_url") },
                                authorIsSquare = !cAnon && cTier.isOrg && ca?.let { KruzSupabaseClient.optClean(it, "avatar_shape") } == "square",
                                authorVerified = !cAnon && cTier != SubscriptionTier.FREE,
                                authorIsGov = !cAnon && cTier.isGov,
                                affiliatedOrg = if (cAnon) null else ca?.let { KruzSupabaseClient.optClean(it, "affiliated_org") },
                                affiliatedOrgAvatarUrl = if (cAnon) null else ca?.let { KruzSupabaseClient.optClean(it, "affiliated_org_avatar_url") },
                                campus = KruzSupabaseClient.optClean(r, "campus") ?: campus,
                                timeAgo = fmtRelativeTime(KruzSupabaseClient.optClean(co, "created_at")),
                                body = KruzSupabaseClient.optClean(co, "body") ?: "",
                                mediaUrl = KruzSupabaseClient.optClean(co, "media_url"),
                                linkPreview = com.kruz.app.ui.components.KruzLinkPreview.fromJson(co.optJSONObject("link_preview_json")),
                                score = co.optInt("likes_count", 0),
                                liked = cId in myLikedComments,
                                reposted = cId in myRepostedComments,
                                reposts = co.optInt("reposts_count", 0),
                                bookmarked = cId in myBookmarkedCommentIds,
                                quotes = co.optInt("quotes_count", 0),
                                isOp = postAuthorId.isNotBlank() && cAuthorId == postAuthorId,
                                anonymousMask = cAnon,
                            )
                            KruzSupabaseClient.optClean(co, "parent_comment_id") to item
                        },
                    )
                    loadedSquad.add(
                        SquadThreadItem(
                            id = postId,
                            community = slugRaw,
                            communityMono = slugRaw.removePrefix("k/").take(2).uppercase().ifBlank { "KG" },
                            communityBg = 0xFF2C2C32,
                            communityAvatarUrl = commIcon,
                            author = if (isAnonPost) "Anonymous" else aHandle,
                            authorAvatarUrl = if (isAnonPost) null else aAvatarUrl,
                            authorIsSquare = !isAnonPost && aIsSquare,
                            authorVerified = !isAnonPost && aTier != SubscriptionTier.FREE,
                            authorIsGov = !isAnonPost && aTier.isGov,
                            campus = KruzSupabaseClient.optClean(r, "campus") ?: campus,
                            timeAgo = fmtRelativeTime(rawCreated),
                            createdAtIso = rawCreated.orEmpty(),
                            flair = KruzSupabaseClient.optClean(r, "flair") ?: if (isAnonPost) "Anonymous" else "",
                            flairId = KruzSupabaseClient.optClean(r, "flair_id"),
                            flairColor = KruzSupabaseClient.optClean(r, "flair_color"),
                            flairTextColor = KruzSupabaseClient.optClean(r, "flair_text_color"),
                            anonymousMask = isAnonPost,
                            affiliatedOrg = if (isAnonPost) null else aAffil,
                            affiliatedOrgAvatarUrl = if (isAnonPost) null else aAffilAvatar,
                            title = KruzSupabaseClient.optClean(r, "title") ?: "",
                            body = KruzSupabaseClient.optClean(r, "body") ?: "",
                            mediaItems = mediaList,
                            linkPreview = com.kruz.app.ui.components.KruzLinkPreview.fromJson(r.optJSONObject("link_preview_json")),
                            score = r.optInt("upvotes_count", 0),
                            downvotes = r.optInt("downvotes_count", 0),
                            userVote = mySquadVotes[postId] ?: 0,
                            joined = slugKey in joinedLowerSet,
                            bookmarked = postId in myBookmarkedPosts,
                            reposts = r.optInt("reposts_count", 0),
                            reposted = postId in myRepostedPosts,
                            commentCount = maxOf(r.optInt("replies_count", 0), rawComments.size),
                            comments = sqComments,
                            views = r.optInt("views_count", 0),
                            avgDwellMs = r.optInt("avg_dwell_ms", 0),
                            skips = r.optInt("skips_count", 0),
                            editedAt = KruzSupabaseClient.optClean(r, "edited_at"),
                            editCount = r.optInt("edit_count", 0),
                        ),
                    )
                }
                "reel" -> {
                    val reelAuthorId = KruzSupabaseClient.optClean(r, "author_id").orEmpty()
                    val rlComments = assembleReelCommentTree(
                        rawComments.map { co ->
                            val ca = co.optJSONObject("author")
                            val cId = co.optString("id")
                            val cAnon = co.optBoolean("anonymous_mask", false)
                            val rawAuthorId = KruzSupabaseClient.optClean(co, "author_id").orEmpty()
                            val myUid = KruzSupabaseClient.currentUserId.orEmpty()
                            val cAuthorId = if (!cAnon || (myUid.isNotBlank() && rawAuthorId == myUid)) rawAuthorId else ""
                            val cHandle = if (cAnon) "Anonymous" else (ca?.let { KruzSupabaseClient.optClean(it, "handle") } ?: "kruz_user")
                            val cName = if (cAnon) "Anonymous" else (ca?.let { KruzSupabaseClient.optClean(it, "display_name") ?: cHandle } ?: cHandle)
                            val cTier = if (cAnon) SubscriptionTier.FREE else parseTier(ca?.let { KruzSupabaseClient.optClean(it, "account_tier") })
                            val item = ReelCommentItem(
                                id = cId,
                                authorId = cAuthorId,
                                user = cHandle,
                                initials = if (cAnon) "?" else cName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "K" },
                                accentHex = if (cAnon) 0xFF2C2C32 else 0xFF2E323B,
                                avatarUrl = if (cAnon) null else ca?.let { KruzSupabaseClient.optClean(it, "avatar_url") },
                                text = KruzSupabaseClient.optClean(co, "body") ?: "",
                                mediaUrl = KruzSupabaseClient.optClean(co, "media_url"),
                                timeAgo = fmtRelativeTime(KruzSupabaseClient.optClean(co, "created_at")),
                                likes = co.optInt("likes_count", 0),
                                liked = cId in myLikedComments,
                                reposts = co.optInt("reposts_count", 0),
                                reposted = cId in myRepostedComments,
                                bookmarks = co.optInt("bookmarks_count", 0),
                                bookmarked = cId in myBookmarkedCommentIds,
                                quotes = co.optInt("quotes_count", 0),
                                isCreator = !cAnon && reelAuthorId.isNotBlank() && cAuthorId == reelAuthorId,
                                isVerified = !cAnon && cTier != SubscriptionTier.FREE,
                                isOrg = !cAnon && cTier.isOrg,
                                isGov = !cAnon && cTier.isGov,
                                affiliatedOrg = if (cAnon) null else ca?.let { KruzSupabaseClient.optClean(it, "affiliated_org") },
                                affiliatedOrgAvatarUrl = if (cAnon) null else ca?.let { KruzSupabaseClient.optClean(it, "affiliated_org_avatar_url") },
                                likedByCreator = co.optBoolean("liked_by_creator", false),
                                editedAt = KruzSupabaseClient.optClean(co, "edited_at"),
                                editCount = co.optInt("edit_count", 0),
                                anonymousMask = cAnon,
                            )
                            KruzSupabaseClient.optClean(co, "parent_comment_id") to item
                        },
                    )
                    loadedReels.add(
                        ReelCardItem(
                            id = postId,
                            creatorHandle = aHandle,
                            creatorName = aName,
                            creatorInitials = aInit,
                            creatorColor = 0xFF2E323B,
                            creatorAvatarUrl = aAvatarUrl,
                            creatorVerified = aTier != SubscriptionTier.FREE,
                            creatorIsOrg = aTier.isOrg,
                            creatorIsGov = aTier.isGov,
                            creatorIsSquare = aIsSquare,
                            affiliatedOrg = aAffil,
                            affiliatedOrgAvatarUrl = aAffilAvatar,
                            campus = KruzSupabaseClient.optClean(r, "campus") ?: campus,
                            badge = if (r.optBoolean("is_live_pk")) "LIVE PK" else "REEL",
                            caption = KruzSupabaseClient.optClean(r, "body") ?: "",
                            soundTitle = KruzSupabaseClient.optClean(r, "sound_title") ?: "Original audio",
                            backdropHex = 0xFF141418,
                            posterRes = null,
                            posterUrl = reelThumbUrl ?: mediaList.firstOrNull()?.url,
                            videoUrl = reelVideoUrl ?: mediaList.firstOrNull { it.isVideo }?.url ?: mediaList.firstOrNull()?.url,
                            thumbnailUrl = reelThumbUrl,
                            isLivePk = r.optBoolean("is_live_pk"),
                            likes = r.optInt("likes_count", 0),
                            liked = postId in myLikedPosts,
                            bookmarked = postId in myBookmarkedPosts,
                            shares = r.optInt("reposts_count", 0),
                            commentCount = maxOf(r.optInt("replies_count", 0), rawComments.size),
                            timeAgo = fmtRelativeTime(KruzSupabaseClient.optClean(r, "created_at")),
                            comments = rlComments,
                            views = r.optInt("views_count", 0),
                            avgDwellMs = r.optInt("avg_dwell_ms", 0),
                            watchCompletions = r.optInt("watch_completions_count", 0),
                            rewatches = r.optInt("rewatches_count", 0),
                            skips = r.optInt("skips_count", 0),
                            editedAt = KruzSupabaseClient.optClean(r, "edited_at"),
                            editCount = r.optInt("edit_count", 0),
                        ),
                    )
                }
            }
        }
        posts = assemblePulseThreads(loadedPulse).filterNot { it.id in rankingSignals.hiddenPostIds }
        threads = loadedSquad.filterNot { it.id in rankingSignals.hiddenPostIds }
        if (loadedReels.isNotEmpty()) {
            val filteredReels = loadedReels.filterNot { it.id in rankingSignals.hiddenPostIds }
            reels = filteredReels
            scope.launch {
                val frArr = runCatching { KruzSupabaseClient.listReelFriendReposts(filteredReels.map { it.id }) }.getOrNull()
                if (frArr != null && frArr.length() > 0) {
                    val frMap = mutableMapOf<String, org.json.JSONObject>()
                    for (fi in 0 until frArr.length()) {
                        val fo = frArr.optJSONObject(fi) ?: continue
                        val fpid = fo.optString("post_id")
                        if (fpid.isNotBlank()) frMap[fpid] = fo
                    }
                    if (frMap.isNotEmpty()) {
                        reels = reels.map { rl ->
                            val fo = frMap[rl.id] ?: return@map rl
                            val fn = KruzSupabaseClient.optClean(fo, "display_name") ?: KruzSupabaseClient.optClean(fo, "handle") ?: return@map rl
                            val ftier = parseTier(KruzSupabaseClient.optClean(fo, "account_tier"))
                            rl.copy(
                                friendRepostAuthor = fn,
                                friendRepostInitials = fn.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "K" },
                                friendRepostAvatarUrl = KruzSupabaseClient.optClean(fo, "avatar_url"),
                                friendRepostIsSquare = ftier.isOrg && KruzSupabaseClient.optClean(fo, "avatar_shape") == "square",
                                friendRepostNote = KruzSupabaseClient.optClean(fo, "note"),
                            )
                        }
                    }
                }
            }
        }
        scope.launch {
            val rcArr = runCatching { KruzSupabaseClient.listFeedRepostedComments(20) }.getOrNull()
            if (rcArr != null) {
                feedRepostedComments = parseRepostedCommentItems(rcArr)
            }
        }

        bookmarkedComments = buildList {
            for (bi in 0 until bcJson.length()) {
                val b = bcJson.optJSONObject(bi) ?: continue
                val bTier = parseTier(KruzSupabaseClient.optClean(b, "account_tier"))
                add(
                    BookmarkedCommentItem(
                        id = b.optString("id"),
                        postId = b.optString("post_id"),
                        postKind = KruzSupabaseClient.optClean(b, "post_kind") ?: "pulse",
                        postBody = KruzSupabaseClient.optClean(b, "post_body") ?: "",
                        postAuthorHandle = KruzSupabaseClient.optClean(b, "post_author_handle") ?: "",
                        authorName = KruzSupabaseClient.optClean(b, "display_name") ?: KruzSupabaseClient.optClean(b, "handle") ?: "Kruz User",
                        handle = KruzSupabaseClient.optClean(b, "handle") ?: "",
                        avatarUrl = KruzSupabaseClient.optClean(b, "avatar_url"),
                        isSquareAvatar = bTier.isOrg && KruzSupabaseClient.optClean(b, "avatar_shape") == "square",
                        verified = bTier != SubscriptionTier.FREE,
                        isOrg = bTier.isOrg,
                        isGov = bTier.isGov,
                        affiliatedOrg = KruzSupabaseClient.optClean(b, "affiliated_org"),
                        affiliatedOrgAvatarUrl = KruzSupabaseClient.optClean(b, "affiliated_org_avatar_url"),
                        body = KruzSupabaseClient.optClean(b, "body") ?: "",
                        likes = b.optInt("likes_count", 0),
                        reposts = b.optInt("reposts_count", 0),
                        quotes = b.optInt("quotes_count", 0),
                        viewerLiked = b.optBoolean("viewer_liked", false),
                        viewerReposted = b.optBoolean("viewer_reposted", false),
                        timeAgo = fmtRelativeTime(KruzSupabaseClient.optClean(b, "created_at")),
                    ),
                )
            }
        }

        val viewedStoryIds = mutableSetOf<String>()
        val likedStoryIds = mutableSetOf<String>()
        for (vi in 0 until myStoryViewsJson.length()) {
            val v = myStoryViewsJson.optJSONObject(vi) ?: continue
            val sid = v.optString("story_id")
            if (sid.isNotBlank()) {
                viewedStoryIds.add(sid)
                if (v.optBoolean("liked", false)) likedStoryIds.add(sid)
            }
        }
        val slidesByAuthor = linkedMapOf<String, MutableList<StorySlideItem>>()
        val authorMeta = mutableMapOf<String, org.json.JSONObject>()
        for (si in 0 until stJson.length()) {
            val s = stJson.optJSONObject(si) ?: continue
            if (KruzSupabaseClient.resolveEffectiveAccountStatus(s) == "suspended") continue
            val aid = s.optString("author_id")
            val sid = s.optString("id")
            if (aid.isBlank() || sid.isBlank()) continue
            if (isStoryExpiredIso(KruzSupabaseClient.optClean(s, "expires_at"))) continue
            authorMeta[aid] = s
            val locStyleInt = when (KruzSupabaseClient.optClean(s, "location_style") ?: "0") {
                "dark", "1" -> 1
                "coral", "2" -> 2
                else -> 0
            }
            val rawTxtStyle = KruzSupabaseClient.optClean(s, "text_style") ?: "0"
            val txtStyleInt = when (rawTxtStyle) {
                "white" -> 1
                "coral" -> 2
                else -> rawTxtStyle.toIntOrNull()?.coerceAtLeast(0) ?: s.optInt("text_style", 0).coerceAtLeast(0)
            }
            slidesByAuthor.getOrPut(aid) { mutableListOf() }.add(
                StorySlideItem(
                    id = sid,
                    type = s.optString("slide_type", "text"),
                    mediaUri = KruzSupabaseClient.optClean(s, "media_url"),
                    mediaFit = KruzSupabaseClient.optClean(s, "media_fit") ?: "fit",
                    sharedPost = com.kruz.app.media.parseStorySharedPostJson(s.optJSONObject("shared_post")),
                    bgHexStart = com.kruz.app.media.parseStoryCssHex(KruzSupabaseClient.optClean(s, "bg_hex_start"), 0xFF141720L),
                    bgHexEnd = com.kruz.app.media.parseStoryCssHex(KruzSupabaseClient.optClean(s, "bg_hex_end"), 0xFF0A0B0EL),
                    caption = KruzSupabaseClient.optClean(s, "caption").orEmpty(),
                    musicTag = KruzSupabaseClient.optClean(s, "music_tag"),
                    campusSticker = KruzSupabaseClient.optClean(s, "location_label"),
                    locationStyle = locStyleInt,
                    locationOffsetX = s.optDouble("location_offset_x", 0.0).toFloat(),
                    locationOffsetY = s.optDouble("location_offset_y", 0.0).toFloat(),
                    textOverlay = KruzSupabaseClient.optClean(s, "text_overlay").orEmpty(),
                    textStyle = txtStyleInt,
                    timeAgo = fmtRelativeTime(KruzSupabaseClient.optClean(s, "created_at")),
                    liked = sid in likedStoryIds,
                    viewsCount = s.optInt("views_count", 0),
                    stickersJson = s.optJSONArray("stickers_json")?.toString() ?: "[]",
                    filterId = KruzSupabaseClient.optClean(s, "filter_id"),
                ),
            )
        }
        val myCurrentUid = KruzSupabaseClient.currentUserId
        var loadedSelfStory: StoryUserGroup? = null
        val loadedOtherStories = mutableListOf<StoryUserGroup>()
        slidesByAuthor.forEach { (aid, sList) ->
            val m = authorMeta[aid] ?: return@forEach
            val sTier = parseTier(KruzSupabaseClient.optClean(m, "account_tier"))
            val sHandle = KruzSupabaseClient.optClean(m, "handle") ?: "user"
            val sName = KruzSupabaseClient.optClean(m, "display_name") ?: sHandle
            val isSelfGroup = myCurrentUid != null && aid == myCurrentUid
            val group = StoryUserGroup(
                id = aid,
                authorName = sName,
                handle = sHandle,
                campus = KruzSupabaseClient.optClean(m, "campus") ?: campus,
                initials = sName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "K" },
                accentHex = 0xFF2E323B,
                avatarUrl = KruzSupabaseClient.optClean(m, "avatar_url"),
                isSquareAvatar = sTier.isOrg && KruzSupabaseClient.optClean(m, "avatar_shape") == "square",
                verified = sTier != SubscriptionTier.FREE,
                isGov = sTier.isGov,
                affiliatedOrg = KruzSupabaseClient.optClean(m, "affiliated_org"),
                affiliatedOrgAvatarUrl = KruzSupabaseClient.optClean(m, "affiliated_org_avatar_url"),
                isCloseFriends = sList.any { false },
                isSelf = isSelfGroup,
                seen = if (isSelfGroup) false else sList.all { it.id in viewedStoryIds },
                slides = sList,
            )
            if (isSelfGroup) loadedSelfStory = group else loadedOtherStories.add(group)
        }
        selfStory = loadedSelfStory
        stories = loadedOtherStories
        isHydratingFeed = false

        val (memberships, convArr, msgArr, peerProfilesByConv, pinnedMsgIdsByConv, profilesByUserId) = KruzSupabaseClient.fetchMyConversations()
        val convById = mutableMapOf<String, org.json.JSONObject>()
        for (i in 0 until convArr.length()) {
            convArr.optJSONObject(i)?.let { obj ->
                val cid = obj.optString("id")
                if (cid.isNotBlank()) convById[cid] = obj
            }
        }
        val rawMsgById = mutableMapOf<String, org.json.JSONObject>()
        for (i in 0 until msgArr.length()) {
            msgArr.optJSONObject(i)?.let { mo ->
                val mid = mo.optString("id")
                if (mid.isNotBlank()) rawMsgById[mid] = mo
            }
        }
        val msgsByConv = mutableMapOf<String, MutableList<ChatMessageItem>>()
        for (i in 0 until msgArr.length()) {
            val m = msgArr.optJSONObject(i) ?: continue
            val cid = m.optString("conversation_id")
            if (cid.isBlank()) continue
            val senderUid = m.optString("sender_id")
            val isMine = senderUid == myUid
            val senderProf = profilesByUserId[senderUid]
            val senderTierRaw = senderProf?.let { KruzSupabaseClient.optClean(it, "account_tier") } ?: "free"
            val senderTier = parseTier(senderTierRaw)
            val senderNameVal = if (isMine) userName.ifBlank { "You" } else senderProf?.let { KruzSupabaseClient.optClean(it, "display_name") ?: KruzSupabaseClient.optClean(it, "handle") }
            val senderAvatarVal = if (!isMine) senderProf?.let { KruzSupabaseClient.optClean(it, "avatar_url") } else null
            val senderSquareVal = !isMine && senderTier.isOrg && senderProf?.let { KruzSupabaseClient.optClean(it, "avatar_shape") } == "square"
            val senderVerifiedVal = if (isMine) subscriptionTier != SubscriptionTier.FREE else senderTier != SubscriptionTier.FREE
            val senderIsOrgVal = if (isMine) subscriptionTier.isOrg else senderTier.isOrg
            val senderIsGovVal = if (isMine) subscriptionTier.isGov else senderTier.isGov
            val senderAffOrgVal = if (isMine) userAffiliatedOrg else senderProf?.let { KruzSupabaseClient.optClean(it, "affiliated_org") }
            val senderAffUrlVal = if (isMine) userAffiliatedOrgAvatarUrl else senderProf?.let { KruzSupabaseClient.optClean(it, "affiliated_org_avatar_url") }
            val unsent = !m.isNull("unsent_at") && m.optString("unsent_at").isNotBlank()
            val rawMediaType = KruzSupabaseClient.optClean(m, "media_type")
            val rawBody = if (unsent) "" else m.optString("body")
            val isSysEvent = !unsent && isSystemGroupMessage(rawMediaType, rawBody)
            val replyToId = KruzSupabaseClient.optClean(m, "reply_to_id")
            val replyRefObj = replyToId?.let { rawMsgById[it] }
            val replyRef = if (replyRefObj != null && replyToId != null) {
                val rSenderUid = replyRefObj.optString("sender_id")
                val rIsMine = rSenderUid == myUid
                val rSenderProf = profilesByUserId[rSenderUid]
                val rSenderTier = parseTier(rSenderProf?.let { KruzSupabaseClient.optClean(it, "account_tier") })
                val rAuthor = if (rIsMine) "You" else rSenderProf?.let { KruzSupabaseClient.optClean(it, "display_name") ?: KruzSupabaseClient.optClean(it, "handle") } ?: "Member"
                val rUnsent = !replyRefObj.isNull("unsent_at") && replyRefObj.optString("unsent_at").isNotBlank()
                val rText = when {
                    rUnsent -> "Message unsent"
                    replyRefObj.optString("body").isNotBlank() -> replyRefObj.optString("body")
                    replyRefObj.optBoolean("is_voice_note", false) -> "Voice note"
                    KruzSupabaseClient.optClean(replyRefObj, "media_type") == "sticker" -> "Sticker"
                    KruzSupabaseClient.optClean(replyRefObj, "media_type") == "video" -> "Video"
                    KruzSupabaseClient.optClean(replyRefObj, "media_type") == "image" -> "Photo"
                    else -> "Message"
                }
                ReplyRef(
                    author = rAuthor,
                    text = rText,
                    messageId = replyToId,
                    authorVerified = if (rIsMine) subscriptionTier != SubscriptionTier.FREE else rSenderTier != SubscriptionTier.FREE,
                    authorIsOrg = if (rIsMine) subscriptionTier.isOrg else rSenderTier.isOrg,
                    authorIsGov = if (rIsMine) subscriptionTier.isGov else rSenderTier.isGov,
                    authorAffiliatedOrg = if (rIsMine) userAffiliatedOrg else rSenderProf?.let { KruzSupabaseClient.optClean(it, "affiliated_org") },
                    authorAffiliatedOrgAvatarUrl = if (rIsMine) userAffiliatedOrgAvatarUrl else rSenderProf?.let { KruzSupabaseClient.optClean(it, "affiliated_org_avatar_url") },
                )
            } else null
            val list = msgsByConv.getOrPut(cid) { mutableListOf() }
            list.add(
                ChatMessageItem(
                    id = m.optString("id"),
                    sender = if (isSysEvent) "system" else if (isMine) "me" else "them",
                    senderId = senderUid.ifBlank { null },
                    senderName = senderNameVal,
                    senderAvatarUrl = senderAvatarVal,
                    senderIsSquare = senderSquareVal,
                    senderVerified = senderVerifiedVal,
                    senderIsOrg = senderIsOrgVal,
                    senderIsGov = senderIsGovVal,
                    senderAffiliatedOrg = senderAffOrgVal,
                    senderAffiliatedOrgAvatarUrl = senderAffUrlVal,
                    text = if (isSysEvent) formatSystemGroupText(rawBody, isMine) else rawBody,
                    linkPreview = if (isSysEvent || m.optString("unsent_at").isNotBlank() && m.optString("unsent_at") != "null") null else com.kruz.app.ui.components.KruzLinkPreview.fromJson(m.optJSONObject("link_preview_json")),
                    time = m.optString("created_at").take(16).substringAfter("T", "now"),
                    isVoiceNote = m.optBoolean("is_voice_note", false) || rawMediaType.equals("audio", true) || rawMediaType.equals("voice", true),
                    voiceDuration = KruzSupabaseClient.optClean(m, "voice_duration"),
                    mediaUrl = KruzSupabaseClient.optClean(m, "media_url"),
                    mediaType = if (isSysEvent) "system" else rawMediaType,
                    attachment = parseChatAttachment(m.optJSONObject("attachment")),
                    replyTo = replyRef,
                    storyReply = parseStoryReplyAttachment(m.optJSONObject("story_reply")),
                    edited = !m.isNull("edited_at") && m.optString("edited_at").isNotBlank(),
                    unsent = unsent,
                    status = normalizeReceiptStatus(KruzSupabaseClient.optClean(m, "status")),
                    createdAtIso = m.optString("created_at", ""),
                ),
            )
        }
        val loadedChats = mutableListOf<ChatThreadItem>()
        for (i in 0 until memberships.length()) {
            val mem = memberships.optJSONObject(i) ?: continue
            val cid = mem.optString("conversation_id")
            if (cid.isBlank()) continue
            val conv = convById[cid]
            val isGroup = conv?.optString("kind") == "group"
            val peer = if (!isGroup) peerProfilesByConv[cid] else null
            val peerHandle = peer?.let { KruzSupabaseClient.optClean(it, "handle") }
            val peerDisplayName = peer?.let { KruzSupabaseClient.optClean(it, "display_name") ?: peerHandle }
            val peerTierRaw = peer?.let { KruzSupabaseClient.optClean(it, "account_tier") } ?: "free"
            val peerTier = SubscriptionTier.values().firstOrNull { it.name.equals(peerTierRaw, ignoreCase = true) } ?: SubscriptionTier.FREE
            val title = if (isGroup) {
                conv?.let { KruzSupabaseClient.optClean(it, "title") } ?: "Group chat"
            } else {
                peerDisplayName?.ifBlank { peerHandle ?: "Direct message" } ?: "Direct message"
            }
            val desc = conv?.let { KruzSupabaseClient.optClean(it, "description") }.orEmpty()
            val rArr = conv?.optJSONArray("rules")
            val rList = buildList {
                if (rArr != null) for (ri in 0 until rArr.length()) rArr.optString(ri).takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }?.let { add(it) }
            }
            val cMsgs = promoteOutgoingReceipts(msgsByConv[cid].orEmpty())
            val last = cMsgs.lastOrNull()
            val creator = conv?.let { KruzSupabaseClient.optClean(it, "created_by") }
            val isSquareConv = conv?.optBoolean("is_global_square", false) ?: false
            val memRoleLower = mem.optString("role").lowercase()
            loadedChats.add(
                ChatThreadItem(
                    id = cid,
                    type = if (isGroup) "group" else "dm",
                    name = title,
                    subtitle = when {
                        last?.unsent == true -> "Message unsent"
                        last?.isVoiceNote == true -> "Voice note (${last.voiceDuration ?: "0:05"})"
                        last?.mediaType == "sticker" || last?.attachment?.kind == "sticker" -> "Sticker"
                        last?.mediaType == "gif" -> "GIF"
                        last?.mediaType == "video" -> if (!last.text.isNullOrBlank()) last.text else "Video"
                        last?.mediaType == "image" -> if (!last.text.isNullOrBlank()) last.text else "Photo"
                        last?.attachment?.kind == "location" -> "Location"
                        last?.attachment?.kind == "post" -> "Shared a post"
                        !last?.text.isNullOrBlank() -> com.kruz.app.push.KruzNotificationHelper.sanitizeForInAppDisplay(last!!.text)
                        !isGroup && !peerHandle.isNullOrBlank() -> "@$peerHandle"
                        desc.isNotBlank() -> desc
                        else -> "Start chatting"
                    },
                    initials = title.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { if (isGroup) "GC" else "DM" },
                    accentHex = if (isGroup) runCatching { android.graphics.Color.parseColor(conv?.let { KruzSupabaseClient.optClean(it, "accent_color") } ?: "#FF4F04").toLong() and 0xFFFFFFFFL }.getOrDefault(0xFFFF4F04) else 0xFF2E323B,
                    avatarUrl = if (isGroup) conv?.let { KruzSupabaseClient.optClean(it, "avatar_url") } else peer?.let { KruzSupabaseClient.optClean(it, "avatar_url") },
                    bannerUrl = conv?.let { KruzSupabaseClient.optClean(it, "banner_url") },
                    description = desc,
                    rules = rList,
                    inviteCode = conv?.let { KruzSupabaseClient.optClean(it, "invite_code") },
                    isPublic = conv?.optBoolean("is_public", true) ?: true,
                    isAdmin = isGroup && (
                        (if (isSquareConv) memRoleLower in setOf("owner", "admin", "mod") else memRoleLower in setOf("owner", "admin")) ||
                        (creator != null && creator == myUid)
                    ),
                    creatorId = creator,
                    peerUserId = peer?.let { KruzSupabaseClient.optClean(it, "id") },
                    peerHandle = peerHandle,
                    verified = !isGroup && peerTier != SubscriptionTier.FREE,
                    isGov = !isGroup && peerTier.isGov,
                    isSquareAvatar = if (isGroup) true else (peerTier.isOrg && peer?.let { KruzSupabaseClient.optClean(it, "avatar_shape") } == "square"),
                    affiliatedOrg = if (!isGroup) peer?.let { KruzSupabaseClient.optClean(it, "affiliated_org") } else null,
                    affiliatedOrgAvatarUrl = if (!isGroup) peer?.let { KruzSupabaseClient.optClean(it, "affiliated_org_avatar_url") } else null,
                    memberCount = conv?.optInt("members_count", 1) ?: 1,
                    encrypted = !isGroup,
                    unread = mem.optInt("unread_count", 0),
                    lastTime = last?.time ?: "now",
                    pinned = mem.optBoolean("pinned", false),
                    muted = mem.optBoolean("muted", false) || isFutureIso(KruzSupabaseClient.optClean(mem, "snoozed_until")),
                    pinnedMessageIds = pinnedMsgIdsByConv[cid].orEmpty(),
                    isGlobalSquare = conv?.optBoolean("is_global_square", false) ?: false,
                    slowModeSeconds = conv?.optInt("slow_mode_seconds", 0) ?: 0,
                    isReadOnly = conv?.optBoolean("is_read_only", false) ?: false,
                    myRole = (KruzSupabaseClient.optClean(mem, "role") ?: "member").lowercase(),
                    mutedUntil = KruzSupabaseClient.optClean(mem, "muted_until"),
                    notifyMemberJoins = if (mem.has("notify_member_joins") && !mem.isNull("notify_member_joins")) mem.optBoolean("notify_member_joins", true) else true,
                    lastActivityAtMs = maxOf(
                        parseIsoToEpochMs(last?.createdAtIso),
                        parseIsoToEpochMs(conv?.let { KruzSupabaseClient.optClean(it, "last_message_at") }),
                        parseIsoToEpochMs(conv?.let { KruzSupabaseClient.optClean(it, "updated_at") }),
                        parseIsoToEpochMs(conv?.let { KruzSupabaseClient.optClean(it, "created_at") }),
                    ),
                    pinnedAtMs = parseIsoToEpochMs(KruzSupabaseClient.optClean(mem, "pinned_at")),
                    messages = cMsgs,
                ),
            )
        }
        if (loadedChats.isNotEmpty() || chats.isEmpty()) {
            val prevById = chats.associateBy { it.id }
            chats = loadedChats.map { fresh ->
                val prev = prevById[fresh.id] ?: return@map fresh
                val freshIds = fresh.messages.map { it.id }.toSet()
                val preserved = prev.messages.filter { pm ->
                    pm.id !in freshIds && (
                        pm.id.startsWith("m-") && fresh.messages.none { fm ->
                            fm.sender == "me" && fm.isVoiceNote == pm.isVoiceNote &&
                                (
                                    (!pm.mediaUrl.isNullOrBlank() && fm.mediaUrl == pm.mediaUrl) ||
                                        (pm.text.isNotBlank() && fm.text == pm.text && fm.mediaUrl.isNullOrBlank() && pm.mediaUrl.isNullOrBlank())
                                    )
                        } ||
                        parseIsoToEpochMs(pm.createdAtIso) > (fresh.messages.maxOfOrNull { parseIsoToEpochMs(it.createdAtIso) } ?: 0L)
                    )
                }
                if (preserved.isEmpty()) fresh
                else {
                    val mergedMsgs = promoteOutgoingReceipts(
                        (fresh.messages + preserved)
                            .distinctBy { it.id }
                            .sortedBy { m -> parseIsoToEpochMs(m.createdAtIso).let { ms -> if (ms > 0L) ms else Long.MAX_VALUE } },
                    )
                    val lastM = mergedMsgs.lastOrNull()
                    fresh.copy(
                        messages = mergedMsgs,
                        lastTime = lastM?.time ?: fresh.lastTime,
                        lastActivityAtMs = maxOf(fresh.lastActivityAtMs, prev.lastActivityAtMs),
                    )
                }
            }
            if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                val toDeliver = loadedChats.filter {
                    it.id.length == 36 && it.unread > 0 && it.id != com.kruz.app.push.KruzNotificationHelper.activeForegroundConversationId
                }.take(8).map { it.id }
                if (toDeliver.isNotEmpty()) {
                    scope.launch {
                        toDeliver.forEach { cid -> KruzSupabaseClient.markConversationDelivered(cid) }
                    }
                }
            }
        }
        if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
            scope.launch {
                val loadedDrafts = runCatching { KruzSupabaseClient.fetchPostDrafts() }.getOrDefault(emptyList())
                val loadedScheduled = runCatching { KruzSupabaseClient.fetchMyScheduledPosts() }.getOrDefault(emptyList())
                savedDrafts = loadedDrafts
                scheduledPosts = loadedScheduled
                com.kruz.app.push.KruzDraftReminderScheduler.syncDraftReminders(ctx, loadedDrafts)
            }
        }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (_: Throwable) {
            isHydratingFeed = false
        }
    }
    val rawPalette = DesignTokens.paletteFor(themeMode)
    val themeAnimSpec = tween<Color>(durationMillis = 260)
    val animBgOuter by animateColorAsState(rawPalette.bgOuter, themeAnimSpec, label = "bgOuter")
    val animBgCanvas by animateColorAsState(rawPalette.bgCanvas, themeAnimSpec, label = "bgCanvas")
    val animBgSubtle by animateColorAsState(rawPalette.bgSubtle, themeAnimSpec, label = "bgSubtle")
    val animBgHover by animateColorAsState(rawPalette.bgHover, themeAnimSpec, label = "bgHover")
    val animBgCard by animateColorAsState(rawPalette.bgCard, themeAnimSpec, label = "bgCard")
    val animInkPrimary by animateColorAsState(rawPalette.inkPrimary, themeAnimSpec, label = "inkPrimary")
    val animInkSecondary by animateColorAsState(rawPalette.inkSecondary, themeAnimSpec, label = "inkSecondary")
    val animInkMuted by animateColorAsState(rawPalette.inkMuted, themeAnimSpec, label = "inkMuted")
    val animSheetBg by animateColorAsState(rawPalette.sheetBg, themeAnimSpec, label = "sheetBg")
    val animRailBg by animateColorAsState(rawPalette.railBg, themeAnimSpec, label = "railBg")
    val animChatSheetBg by animateColorAsState(rawPalette.chatSheetBg, themeAnimSpec, label = "chatSheetBg")
    val animChatInputBg by animateColorAsState(rawPalette.chatInputBg, themeAnimSpec, label = "chatInputBg")
    val animChatCardBg by animateColorAsState(rawPalette.chatCardBg, themeAnimSpec, label = "chatCardBg")
    val palette = rawPalette.copy(
        bgOuter = animBgOuter,
        bgCanvas = animBgCanvas,
        bgSubtle = animBgSubtle,
        bgHover = animBgHover,
        bgCard = animBgCard,
        inkPrimary = animInkPrimary,
        inkSecondary = animInkSecondary,
        inkMuted = animInkMuted,
        sheetBg = animSheetBg,
        railBg = animRailBg,
        chatSheetBg = animChatSheetBg,
        chatInputBg = animChatInputBg,
        chatCardBg = animChatCardBg,
    )
    val density = LocalDensity.current
    val imeInsets = WindowInsets.ime
    val imeOpen by remember(imeInsets, density) {
        derivedStateOf { imeInsets.getBottom(density) > 0 }
    }
    val layoutInfo = rememberKruzLayoutInfo(ctx as? android.app.Activity)
    val isCompact = layoutInfo.widthClass == KruzWidthClass.COMPACT
    val isMedium = layoutInfo.widthClass == KruzWidthClass.MEDIUM
    val isExpanded = layoutInfo.widthClass == KruzWidthClass.EXPANDED
    val isFullBleed = activeTab == KruzTab.VIBE || activeTab == KruzTab.REELS
    val isThreadOpen = (activeTab == KruzTab.PULSE && openPulsePostId != null) ||
        (activeTab == KruzTab.SQUADS && (openSquadPostId != null || squadEditorOpen || !openCommunityPageSlug.isNullOrBlank()))
    val isChatRoomOpen = activeTab == KruzTab.CHAT && (chatRoomOpen || groupEditorOpen)
    val useFloatingChrome = isCompact && !isFullBleed && !isThreadOpen &&
        (activeTab == KruzTab.PULSE || activeTab == KruzTab.SQUADS)
    val autoHideChrome = useFloatingChrome && !showProfile && !showCompose &&
        activeSheet == null && !imeOpen && !showSquadSearch
    val statusTopDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottomDp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val hasMiniSpace = activeSpace != null && !spaceExpanded
    val topBarHeightDp = statusTopDp + 56.dp
    val bottomBarHeightDp = navBottomDp + 61.dp + if (hasMiniSpace) 58.dp else 0.dp
    var topBarHeightPx by remember { mutableFloatStateOf(with(density) { (statusTopDp + 56.dp).toPx() }) }
    var bottomBarHeightPx by remember { mutableFloatStateOf(with(density) { (navBottomDp + 61.dp).toPx() }) }
    val chromeHideState = remember { mutableFloatStateOf(if (initialPreviewRoute == "pulse_top_fade") 1f else 0f) }
    val feedScrollPxState = remember(activeTab) { mutableFloatStateOf(0f) }
    var chromeSnapJob by remember { mutableStateOf<Job?>(null) }
    val topBarIsScrolled by remember {
        derivedStateOf { feedScrollPxState.floatValue > (topBarHeightPx * chromeHideState.floatValue) + 8f }
    }

    LaunchedEffect(activeTab, openPulsePostId, openSquadPostId, drawerState.isOpen, showProfile, activeSheet, showSquadSearch, imeOpen, showSearch, posts.isEmpty(), threads.isEmpty()) {
        if (initialPreviewRoute != "pulse_top_fade") {
            chromeSnapJob?.cancel()
            val anim = Animatable(chromeHideState.floatValue)
            anim.animateTo(0f, tween(180)) { chromeHideState.floatValue = value }
            feedScrollPxState.floatValue = 0f
        }
    }

    val chromeNestedScroll = remember(autoHideChrome, topBarHeightPx) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (autoHideChrome && consumed.y != 0f) {
                    chromeSnapJob?.cancel()
                    feedScrollPxState.floatValue = (feedScrollPxState.floatValue - consumed.y).coerceAtLeast(0f)
                    val range = topBarHeightPx.coerceAtLeast(1f)
                    chromeHideState.floatValue = (chromeHideState.floatValue - consumed.y / range).coerceIn(0f, 1f)
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (autoHideChrome) {
                    val target = if (chromeHideState.floatValue >= 0.45f && feedScrollPxState.floatValue > 12f) 1f else 0f
                    val anim = Animatable(chromeHideState.floatValue)
                    chromeSnapJob = scope.launch {
                        anim.animateTo(target, tween(180, easing = FastOutSlowInEasing)) {
                            chromeHideState.floatValue = value
                        }
                    }
                }
                return Velocity.Zero
            }
        }
    }
    val bookmarkedCount = posts.count { it.bookmarked } + threads.count { it.bookmarked } + reels.count { it.bookmarked } + bookmarkedComments.size
    val unreadNotifs = notifications.count { !it.read }

    val view = LocalView.current
    val darkOverlayOpen = isFullBleed || openStoryIdx != null || showStoryComposer || (activeSpace != null && spaceExpanded) || (showCompose && composeInitialMode == "Reel")
    val useLightSystemBars = !palette.isDark && !darkOverlayOpen
    val useLightNavBars = !palette.isDark && !isFullBleed
    if (!view.isInEditMode) {
        LaunchedEffect(view, useLightSystemBars, useLightNavBars) {
            val activity = view.context as? android.app.Activity
            if (activity != null) {
                val controller = WindowCompat.getInsetsController(activity.window, view)
                controller.isAppearanceLightStatusBars = useLightSystemBars
                controller.isAppearanceLightNavigationBars = useLightNavBars
            }
        }
    }

    fun openContentTarget(
        rawPostId: String,
        rawCommentId: String? = null,
        rawKind: String? = null,
        rawSlug: String? = null,
    ) {
        val postId = rawPostId.trim()
        val commentId = rawCommentId?.trim()?.takeIf { it.isNotBlank() }
        val hintedKind = rawKind?.trim()?.lowercase()?.takeIf { it in setOf("pulse", "squad", "reel") }
        if (postId.isBlank()) return
        showProfile = false
        showSearch = false
        activeSheet = null
        openMediaPayload = null
        val localPulse = findThreadRootForPost(posts, postId)
        val localSquad = threads.firstOrNull { it.id == postId }
        val localReel = reels.firstOrNull { it.id == postId }

        fun hasPulseReply(list: List<PulseReplyItem>, target: String): Boolean =
            list.any { it.id == target || hasPulseReply(it.replies, target) }
        fun hasSquadComment(list: List<SquadCommentItem>, target: String): Boolean =
            list.any { it.id == target || hasSquadComment(it.children, target) }
        fun hasReelComment(list: List<ReelCommentItem>, target: String): Boolean =
            list.any { it.id == target || it.replies.any { rep -> rep.id == target } }

        fun routeLocal(resolvedKind: String, slug: String?) {
            commentFocusNonce += 1
            when (resolvedKind) {
                "reel" -> {
                    activeTab = KruzTab.REELS
                    openReelId = postId
                    openReelComments = commentId != null
                    openReelCommentId = commentId
                }
                "squad" -> {
                    if (!slug.isNullOrBlank()) {
                        val norm = if (slug.startsWith("k/", ignoreCase = true)) slug else "k/$slug"
                        selectedSquadCommunity = norm
                    }
                    activeTab = KruzTab.SQUADS
                    openSquadPostId = postId
                    openSquadCommentId = commentId
                }
                else -> {
                    activeTab = KruzTab.PULSE
                    openPulsePostId = postId
                    openPulseCommentId = commentId
                }
            }
        }

        val needRemoteFetch = when {
            localReel != null -> commentId != null && !hasReelComment(localReel.comments, commentId)
            localSquad != null -> commentId != null && !hasSquadComment(localSquad.comments, commentId)
            localPulse != null -> commentId != null && !hasPulseReply(localPulse.replies, commentId)
            else -> true
        }

        if (!needRemoteFetch) {
            val k = when {
                localReel != null -> "reel"
                localSquad != null -> "squad"
                else -> "pulse"
            }
            routeLocal(k, rawSlug ?: localSquad?.community)
        } else if (!isRobolectric && KruzSupabaseClient.isSignedIn && postId.length == 36) {
            scope.launch {
                val row = KruzSupabaseClient.fetchPostsByIds(listOf(postId)).optJSONObject(0)
                if (row == null) {
                    unavailablePostReason = com.kruz.app.ui.components.PostTombstoneReason.NOT_FOUND
                    return@launch
                }
                if (!KruzSupabaseClient.optClean(row, "deleted_at").isNullOrBlank()) {
                    unavailablePostReason = com.kruz.app.ui.components.PostTombstoneReason.fromServer(
                        KruzSupabaseClient.optClean(row, "deleted_reason"),
                    )
                    return@launch
                }
                val actualKind = (KruzSupabaseClient.optClean(row, "kind") ?: hintedKind ?: "pulse").lowercase()
                val actualSlug = KruzSupabaseClient.optClean(row, "community_slug") ?: rawSlug
                val cArr = runCatching { KruzSupabaseClient.fetchCommentsForPosts(listOf(postId)) }.getOrDefault(org.json.JSONArray())
                val cRows = buildList {
                    for (i in 0 until cArr.length()) cArr.optJSONObject(i)?.let { add(it) }
                }
                val aObj = row.optJSONObject("author")
                val aHandle = aObj?.let { KruzSupabaseClient.optClean(it, "handle") } ?: "kruz_user"
                val aName = aObj?.let { KruzSupabaseClient.optClean(it, "display_name") ?: aHandle } ?: aHandle
                val aTier = parseTier(aObj?.let { KruzSupabaseClient.optClean(it, "account_tier") })
                val aIsSquare = aTier.isOrg && aObj?.let { KruzSupabaseClient.optClean(it, "avatar_shape") } == "square"
                val aAvatarUrl = aObj?.let { KruzSupabaseClient.optClean(it, "avatar_url") }
                val aInit = aName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "K" }
                val rawMedia = row.optJSONArray("media_json")
                val mediaItems = buildList {
                    if (rawMedia != null) {
                        for (mi in 0 until rawMedia.length()) {
                            val mo = rawMedia.optJSONObject(mi) ?: continue
                            val u = KruzSupabaseClient.optClean(mo, "url") ?: continue
                            val th = KruzSupabaseClient.optClean(mo, "thumbnail_url") ?: KruzSupabaseClient.optClean(mo, "poster_url")
                            val isVid = mo.optString("type") == "video" || Regex("\\.(mp4|mov|webm|mkv|m4v)(\\?|$)", RegexOption.IGNORE_CASE).containsMatchIn(u)
                            add(PostMediaItem(url = u, isVideo = isVid, thumbnailUrl = th))
                        }
                    }
                }
                when (actualKind) {
                    "reel" -> {
                        val reelAuthorId = KruzSupabaseClient.optClean(row, "author_id").orEmpty()
                        val builtComments = assembleReelCommentTree(
                            cRows.map { co ->
                                val ca = co.optJSONObject("author")
                                val cId = co.optString("id")
                                val cAnon = co.optBoolean("anonymous_mask", false)
                                val rawAuthorId = KruzSupabaseClient.optClean(co, "author_id").orEmpty()
                                val myUid = KruzSupabaseClient.currentUserId.orEmpty()
                                val cAuthorId = if (!cAnon || (myUid.isNotBlank() && rawAuthorId == myUid)) rawAuthorId else ""
                                val cHandle = if (cAnon) "Anonymous" else (ca?.let { KruzSupabaseClient.optClean(it, "handle") } ?: "kruz_user")
                                val cName = if (cAnon) "Anonymous" else (ca?.let { KruzSupabaseClient.optClean(it, "display_name") ?: cHandle } ?: cHandle)
                                val cTier = if (cAnon) SubscriptionTier.FREE else parseTier(ca?.let { KruzSupabaseClient.optClean(it, "account_tier") })
                                val item = ReelCommentItem(
                                    id = cId,
                                    authorId = cAuthorId,
                                    user = cHandle,
                                    initials = if (cAnon) "?" else cName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "K" },
                                    accentHex = if (cAnon) 0xFF2C2C32 else 0xFF2E323B,
                                    avatarUrl = if (cAnon) null else ca?.let { KruzSupabaseClient.optClean(it, "avatar_url") },
                                    text = KruzSupabaseClient.optClean(co, "body").orEmpty(),
                                    mediaUrl = KruzSupabaseClient.optClean(co, "media_url"),
                                    timeAgo = fmtRelativeTime(KruzSupabaseClient.optClean(co, "created_at")),
                                    likes = co.optInt("likes_count", 0),
                                    reposts = co.optInt("reposts_count", 0),
                                    isCreator = !cAnon && reelAuthorId.isNotBlank() && cAuthorId == reelAuthorId,
                                    isVerified = !cAnon && cTier != SubscriptionTier.FREE,
                                    isOrg = !cAnon && cTier.isOrg,
                                    isGov = !cAnon && cTier.isGov,
                                    affiliatedOrg = if (cAnon) null else ca?.let { KruzSupabaseClient.optClean(it, "affiliated_org") },
                                    affiliatedOrgAvatarUrl = if (cAnon) null else ca?.let { KruzSupabaseClient.optClean(it, "affiliated_org_avatar_url") },
                                    likedByCreator = co.optBoolean("liked_by_creator", false),
                                    anonymousMask = cAnon,
                                )
                                KruzSupabaseClient.optClean(co, "parent_comment_id") to item
                            },
                        )
                        val reelObj = localReel?.copy(comments = builtComments, commentCount = maxOf(row.optInt("replies_count", 0), cRows.size))
                            ?: ReelCardItem(
                                id = postId,
                                creatorName = aName,
                                creatorHandle = aHandle,
                                creatorInitials = aInit,
                                creatorColor = 0xFF2E323B,
                                creatorAvatarUrl = aAvatarUrl,
                                creatorVerified = aTier != SubscriptionTier.FREE,
                                creatorIsOrg = aTier.isOrg,
                                creatorIsGov = aTier.isGov,
                                creatorIsSquare = aIsSquare,
                                affiliatedOrg = aObj?.let { KruzSupabaseClient.optClean(it, "affiliated_org") },
                                affiliatedOrgAvatarUrl = aObj?.let { KruzSupabaseClient.optClean(it, "affiliated_org_avatar_url") },
                                campus = KruzSupabaseClient.optClean(row, "campus") ?: campus,
                                badge = if (row.optBoolean("is_live_pk")) "LIVE PK" else "REEL",
                                caption = KruzSupabaseClient.optClean(row, "body").orEmpty(),
                                soundTitle = KruzSupabaseClient.optClean(row, "sound_title") ?: "Original audio",
                                backdropHex = 0xFF141418,
                                posterUrl = mediaItems.firstOrNull()?.thumbnailUrl ?: mediaItems.firstOrNull()?.url,
                                videoUrl = mediaItems.firstOrNull { it.isVideo }?.url ?: mediaItems.firstOrNull()?.url,
                                thumbnailUrl = mediaItems.firstOrNull()?.thumbnailUrl,
                                isLivePk = row.optBoolean("is_live_pk", false),
                                likes = row.optInt("likes_count", 0),
                                commentCount = maxOf(row.optInt("replies_count", 0), cRows.size),
                                timeAgo = fmtRelativeTime(KruzSupabaseClient.optClean(row, "created_at")),
                                comments = builtComments,
                            )
                        reels = if (reels.any { it.id == postId }) reels.map { if (it.id == postId) reelObj else it } else listOf(reelObj) + reels
                    }
                    "squad" -> {
                        val postAuthorId = KruzSupabaseClient.optClean(row, "author_id").orEmpty()
                        val sqComments = assembleSquadCommentTree(
                            cRows.map { co ->
                                val ca = co.optJSONObject("author")
                                val cId = co.optString("id")
                                val cAuthorId = KruzSupabaseClient.optClean(co, "author_id").orEmpty()
                                val cAnon = co.optBoolean("anonymous_mask", false)
                                val myUid = KruzSupabaseClient.currentUserId.orEmpty()
                                val cHandle = if (cAnon) "Anonymous" else (ca?.let { KruzSupabaseClient.optClean(it, "handle") } ?: "kruz_user")
                                val cTier = if (cAnon) SubscriptionTier.FREE else parseTier(ca?.let { KruzSupabaseClient.optClean(it, "account_tier") })
                                val item = SquadCommentItem(
                                    id = cId,
                                    authorId = if (!cAnon || (myUid.isNotBlank() && cAuthorId == myUid)) cAuthorId else "",
                                    author = cHandle,
                                    authorAvatarUrl = if (cAnon) null else ca?.let { KruzSupabaseClient.optClean(it, "avatar_url") },
                                    authorIsSquare = !cAnon && cTier.isOrg && ca?.let { KruzSupabaseClient.optClean(it, "avatar_shape") } == "square",
                                    authorVerified = !cAnon && cTier != SubscriptionTier.FREE,
                                    authorIsGov = !cAnon && cTier.isGov,
                                    affiliatedOrg = if (cAnon) null else ca?.let { KruzSupabaseClient.optClean(it, "affiliated_org") },
                                    affiliatedOrgAvatarUrl = if (cAnon) null else ca?.let { KruzSupabaseClient.optClean(it, "affiliated_org_avatar_url") },
                                    campus = KruzSupabaseClient.optClean(row, "campus") ?: campus,
                                    timeAgo = fmtRelativeTime(KruzSupabaseClient.optClean(co, "created_at")),
                                    body = KruzSupabaseClient.optClean(co, "body").orEmpty(),
                                    mediaUrl = KruzSupabaseClient.optClean(co, "media_url"),
                                    linkPreview = com.kruz.app.ui.components.KruzLinkPreview.fromJson(co.optJSONObject("link_preview_json")),
                                    score = co.optInt("likes_count", 0),
                                    reposts = co.optInt("reposts_count", 0),
                                    quotes = co.optInt("quotes_count", 0),
                                    isOp = postAuthorId.isNotBlank() && cAuthorId == postAuthorId,
                                    anonymousMask = cAnon,
                                )
                                KruzSupabaseClient.optClean(co, "parent_comment_id") to item
                            },
                        )
                        val slugVal = actualSlug ?: "k/general"
                        val sqObj = localSquad?.copy(comments = sqComments, commentCount = maxOf(row.optInt("replies_count", 0), cRows.size))
                            ?: SquadThreadItem(
                                id = postId,
                                community = slugVal,
                                communityMono = slugVal.removePrefix("k/").take(2).uppercase().ifBlank { "KG" },
                                communityBg = 0xFF2C2C32,
                                author = if (row.optBoolean("anonymous_mask")) "Anonymous" else aHandle,
                                authorAvatarUrl = if (row.optBoolean("anonymous_mask")) null else aAvatarUrl,
                                authorIsSquare = !row.optBoolean("anonymous_mask") && aIsSquare,
                                authorVerified = !row.optBoolean("anonymous_mask") && aTier != SubscriptionTier.FREE,
                                authorIsGov = !row.optBoolean("anonymous_mask") && aTier.isGov,
                                campus = KruzSupabaseClient.optClean(row, "campus") ?: campus,
                                timeAgo = fmtRelativeTime(KruzSupabaseClient.optClean(row, "created_at")),
                                flair = KruzSupabaseClient.optClean(row, "flair") ?: "Discussion",
                                anonymousMask = row.optBoolean("anonymous_mask", false),
                                title = KruzSupabaseClient.optClean(row, "title").orEmpty(),
                                body = KruzSupabaseClient.optClean(row, "body").orEmpty(),
                                mediaItems = mediaItems,
                                score = row.optInt("upvotes_count", 0),
                                downvotes = row.optInt("downvotes_count", 0),
                                reposts = row.optInt("reposts_count", 0),
                                commentCount = maxOf(row.optInt("replies_count", 0), cRows.size),
                                comments = sqComments,
                            )
                        threads = if (threads.any { it.id == postId }) threads.map { if (it.id == postId) sqObj else it } else listOf(sqObj) + threads
                    }
                    else -> {
                        val pReplies = assemblePulseReplyTree(
                            cRows.map { co ->
                                val ca = co.optJSONObject("author")
                                val cId = co.optString("id")
                                val cAnon = co.optBoolean("anonymous_mask", false)
                                val cAuthorId = KruzSupabaseClient.optClean(co, "author_id").orEmpty()
                                val myUid = KruzSupabaseClient.currentUserId.orEmpty()
                                val cHandle = if (cAnon) "anonymous" else (ca?.let { KruzSupabaseClient.optClean(it, "handle") } ?: "kruz_user")
                                val cName = if (cAnon) "Anonymous" else (ca?.let { KruzSupabaseClient.optClean(it, "display_name") ?: cHandle } ?: cHandle)
                                val cTier = if (cAnon) SubscriptionTier.FREE else parseTier(ca?.let { KruzSupabaseClient.optClean(it, "account_tier") })
                                val cMedia = KruzSupabaseClient.optClean(co, "media_url")
                                val item = PulseReplyItem(
                                    id = cId,
                                    authorId = if (!cAnon || (myUid.isNotBlank() && cAuthorId == myUid)) cAuthorId else "",
                                    authorName = cName,
                                    handle = cHandle,
                                    initials = if (cAnon) "?" else cName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "K" },
                                    accentHex = if (cAnon) 0xFF2C2C32 else 0xFF2E323B,
                                    avatarUrl = if (cAnon) null else ca?.let { KruzSupabaseClient.optClean(it, "avatar_url") },
                                    isSquareAvatar = !cAnon && cTier.isOrg && ca?.let { KruzSupabaseClient.optClean(it, "avatar_shape") } == "square",
                                    verified = !cAnon && cTier != SubscriptionTier.FREE,
                                    isGov = !cAnon && cTier.isGov,
                                    affiliatedOrg = if (cAnon) null else ca?.let { KruzSupabaseClient.optClean(it, "affiliated_org") },
                                    affiliatedOrgAvatarUrl = if (cAnon) null else ca?.let { KruzSupabaseClient.optClean(it, "affiliated_org_avatar_url") },
                                    timeAgo = fmtRelativeTime(KruzSupabaseClient.optClean(co, "created_at")),
                                    body = KruzSupabaseClient.optClean(co, "body").orEmpty(),
                                    linkPreview = com.kruz.app.ui.components.KruzLinkPreview.fromJson(co.optJSONObject("link_preview_json")),
                                    mediaItems = cMedia?.let { listOf(PostMediaItem(url = it)) } ?: emptyList(),
                                    likes = co.optInt("likes_count", 0),
                                    reposts = co.optInt("reposts_count", 0),
                                    bookmarks = co.optInt("bookmarks_count", 0),
                                    quotes = co.optInt("quotes_count", 0),
                                    anonymousMask = cAnon,
                                )
                                KruzSupabaseClient.optClean(co, "parent_comment_id") to item
                            },
                        )
                        val pObj = localPulse?.copy(replies = pReplies)
                            ?: PulsePostItem(
                                id = postId,
                                authorName = aName,
                                handle = aHandle,
                                campus = KruzSupabaseClient.optClean(row, "campus") ?: campus,
                                initials = aInit,
                                accentHex = 0xFF2E323B,
                                avatarUrl = aAvatarUrl,
                                isSquareAvatar = aIsSquare,
                                verified = aTier != SubscriptionTier.FREE,
                                isGov = aTier.isGov,
                                affiliatedOrg = aObj?.let { KruzSupabaseClient.optClean(it, "affiliated_org") },
                                affiliatedOrgAvatarUrl = aObj?.let { KruzSupabaseClient.optClean(it, "affiliated_org_avatar_url") },
                                timeAgo = fmtRelativeTime(KruzSupabaseClient.optClean(row, "created_at")),
                                timestampFull = fmtRelativeTime(KruzSupabaseClient.optClean(row, "created_at")),
                                category = "for-you",
                                body = KruzSupabaseClient.optClean(row, "body").orEmpty(),
                                mediaItems = mediaItems,
                                views = row.optInt("views_count", 0),
                                likes = row.optInt("likes_count", 0),
                                reposts = row.optInt("reposts_count", 0),
                                bookmarks = row.optInt("bookmarks_count", 0),
                                replies = pReplies,
                            )
                        posts = if (posts.any { it.id == pObj.id }) posts.map { if (it.id == pObj.id) pObj else it } else posts + pObj
                    }
                }
                routeLocal(actualKind, actualSlug)
            }
        } else {
            routeLocal(hintedKind ?: "pulse", rawSlug)
        }
    }

    val openQuotedPostTarget: (QuotedPostSnapshot) -> Unit = { q ->
        val t = resolveQuotedPostTarget(q)
        openContentTarget(t.postId, t.commentId, t.postKind, t.communitySlug)
    }

    fun openNotificationTarget(n: NotificationItem) {
        notifications = notifications.map { item -> if (item.id == n.id) item.copy(read = true) else item }
        if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
            scope.launch { KruzSupabaseClient.markNotificationsRead(n.id) }
        }
        activeSheet = null
        showProfile = false
        profileInitialVerifiedSheet = false
        liveNotifBanner = null
        when {
            n.type in setOf("message", "message_reaction", "pinned_message", "group_join") -> {
                val exact = n.targetConversationId?.takeIf { it.isNotBlank() }
                    ?: chats.firstOrNull {
                        (!n.actorId.isNullOrBlank() && it.peerUserId == n.actorId) ||
                            (n.actorHandle.isNotBlank() && it.peerHandle.equals(n.actorHandle, ignoreCase = true))
                    }?.id
                if (!exact.isNullOrBlank()) {
                    initialOpenChatThreadId = exact
                    activeTab = KruzTab.CHAT
                } else if (!n.actorId.isNullOrBlank() && KruzSupabaseClient.isSignedIn) {
                    scope.launch {
                        KruzSupabaseClient.startOrGetDm(n.actorId).onSuccess { cid ->
                            initialOpenChatThreadId = cid
                            activeTab = KruzTab.CHAT
                        }.onFailure { activeTab = KruzTab.CHAT }
                    }
                } else {
                    activeTab = KruzTab.CHAT
                }
            }
            n.type == "kz_reward" -> {
                walletInitialSection = "kz"
                activeSheet = "wallet"
            }
            n.type in setOf("tip", "transfer", "subscribe", "withdrawal") -> {
                walletInitialSection = "cash"
                activeSheet = "wallet"
            }
            n.type == "market_trade" -> {
                if (n.targetPostId != null) {
                    activeTab = KruzTab.PULSE
                    openPulsePostId = n.targetPostId
                } else {
                    walletInitialSection = "cash"
                    activeSheet = "wallet"
                }
            }
            n.type == "story_like" -> {
                if (selfStory?.slides?.isNotEmpty() == true) {
                    openStorySlideIdx = 0
                    openStoryIdx = -1
                } else {
                    profileHandle = selfHandle
                    profileInitialTab = 0
                    profileInitialEdit = false
                    profileInitialConnectionsTab = null
                    showProfile = true
                }
            }
            n.type == "call" || n.type == "missed_call" -> {
                showCallsHub = true
                if (KruzSupabaseClient.isSignedIn) {
                    scope.launch {
                        myCalls = parseCallRecords(KruzSupabaseClient.listMyCalls())
                        mutualFriends = parseMutualFriends(KruzSupabaseClient.listMutualFriends())
                    }
                }
            }
            n.type == "game" || n.targetTab == "games" -> {
                val sid = n.metadataJson?.optString("game_session_id").orEmpty()
                    .ifBlank { n.metadataJson?.optString("session_id").orEmpty() }
                if (sid.isNotBlank()) {
                    showGamesHub = false
                    activeGlobalGameId = sid
                } else {
                    showGamesHub = true
                }
            }
            n.type == "achievement" -> {
                val targetHandle = selfHandle.ifBlank { profileHandle }
                achievementsHandle = targetHandle
                achievementsInitialSlug = null
                achievementsIsOwner = true
                showAchievements = true
            }
            n.type == "verification" || n.type == "affiliate" -> {
                profileHandle = selfHandle
                profileInitialTab = 0
                profileInitialEdit = false
                profileInitialConnectionsTab = null
                profileInitialVerifiedSheet = true
                showProfile = true
            }
            n.type in setOf("follow", "profile_visit") && n.actorHandle.isNotBlank() -> {
                profileHandle = n.actorHandle
                profileInitialTab = 0
                profileInitialEdit = false
                profileInitialConnectionsTab = null
                showProfile = true
            }
            n.type == "space" || n.type == "live" -> {
                val targetSpace = spaces.firstOrNull { it.postId != null && it.postId == n.targetPostId }
                    ?: spaces.firstOrNull { it.status == "live" }
                    ?: spaces.firstOrNull()
                if (targetSpace != null) {
                    activeSpace = targetSpace
                    spaceExpanded = true
                } else {
                    activeTab = KruzTab.PULSE
                    expandSpacesNonce += 1
                }
            }
            n.targetTab == "vibe" -> { activeTab = KruzTab.VIBE }
            n.targetTab == "reels" -> {
                if (!n.targetPostId.isNullOrBlank()) {
                    openContentTarget(n.targetPostId, n.targetCommentId, "reel", null)
                } else {
                    activeTab = KruzTab.REELS
                }
            }
            n.targetTab == "squads" || n.type == "community_join" -> {
                if (!n.targetPostId.isNullOrBlank()) {
                    openContentTarget(n.targetPostId, n.targetCommentId, "squad", n.targetCommunitySlug)
                } else {
                    openSquadPostId = null
                    if (!n.targetCommunitySlug.isNullOrBlank()) {
                        val norm = if (n.targetCommunitySlug.startsWith("k/", ignoreCase = true)) n.targetCommunitySlug else "k/${n.targetCommunitySlug}"
                        selectedSquadCommunity = norm
                        openCommunityPageSlug = norm
                    }
                    activeTab = KruzTab.SQUADS
                }
            }
            !n.targetCommunitySlug.isNullOrBlank() -> {
                val norm = if (n.targetCommunitySlug.startsWith("k/", ignoreCase = true)) n.targetCommunitySlug else "k/${n.targetCommunitySlug}"
                selectedSquadCommunity = norm
                openCommunityPageSlug = norm
                activeTab = KruzTab.SQUADS
            }
            !n.targetDraftId.isNullOrBlank() || n.type.equals("draft_reminder", ignoreCase = true) -> {
                val dId = n.targetDraftId.orEmpty()
                val match = savedDrafts.firstOrNull { it.id == dId }
                composeInitialDraft = match
                composeInitialShowDraftsSheet = match == null
                composeInitialMode = when (match?.kind?.lowercase()) {
                    "squad" -> "Squad"
                    "reel" -> "Reel"
                    else -> "Post"
                }
                showCompose = true
            }
            n.targetTab == "chat" -> { activeTab = KruzTab.CHAT }
            n.targetPostId != null -> {
                openContentTarget(n.targetPostId, n.targetCommentId, n.targetTab, n.targetCommunitySlug)
            }
            n.actorHandle.isNotBlank() -> {
                profileHandle = n.actorHandle
                profileInitialTab = 0
                profileInitialEdit = false
                profileInitialConnectionsTab = null
                showProfile = true
            }
            else -> { activeTab = KruzTab.PULSE }
        }
    }

    // Real-time Supabase WebSocket listener (<100ms instant notifications, messages, calls & profile updates)
    var realtimeClientRef by remember { mutableStateOf<com.kruz.app.push.KruzRealtimeClient?>(null) }
    var typingByConversation by remember { mutableStateOf<Map<String, List<com.kruz.app.model.TypingUserInfo>>>(emptyMap()) }
    var activeChatThreadId by remember { mutableStateOf<String?>(null) }
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        com.kruz.app.push.KruzNotificationHelper.isAppInForeground = true
        val obs = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_START,
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> {
                    com.kruz.app.push.KruzNotificationHelper.isAppInForeground = true
                    if (!isRobolectric && com.kruz.app.update.KruzAppUpdater.isSupported) {
                        val st = appUpdateState
                        if (st is com.kruz.app.update.KruzUpdateState.NeedsInstallPermission &&
                            com.kruz.app.update.KruzAppUpdater.canInstallPackages(ctx)
                        ) {
                            com.kruz.app.update.KruzAppUpdater.setAwaitingInstallPermission(ctx, false)
                            appUpdateState = com.kruz.app.update.KruzUpdateState.ReadyToInstall(st.info, st.filePath)
                            showUpdateSheet = true
                            val ok = com.kruz.app.update.KruzAppUpdater.launchInstaller(ctx, st.filePath)
                            if (!ok) {
                                appUpdateState = com.kruz.app.update.KruzUpdateState.Error(
                                    st.info,
                                    "Couldn't open the Android installer. Tap \"Download in browser\" below to install directly.",
                                )
                            }
                        }
                    }
                }
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> com.kruz.app.push.KruzNotificationHelper.isAppInForeground = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(obs)
            com.kruz.app.push.KruzNotificationHelper.isAppInForeground = false
        }
    }
    suspend fun syncConversationMessages(cid: String, limit: Int = 80) {
        if (isRobolectric || !KruzSupabaseClient.isSignedIn || cid.length != 36) return
        val rows = KruzSupabaseClient.fetchConversationMessages(cid, limit)
        if (rows.isEmpty()) return
        val myUid = KruzSupabaseClient.currentUserId.orEmpty()
        val existingChat = chats.firstOrNull { it.id == cid } ?: return
        val knownSenderIds = existingChat.messages.mapNotNull { it.senderId }.toSet()
        val missingSenderIds = rows.mapNotNull { KruzSupabaseClient.optClean(it, "sender_id") }
            .filter { it.isNotBlank() && it != myUid && it !in knownSenderIds }
            .distinct()
        val fetchedProfiles = mutableMapOf<String, org.json.JSONObject>()
        if (missingSenderIds.isNotEmpty()) {
            val pArr = runCatching { KruzSupabaseClient.fetchProfilesByIds(missingSenderIds) }.getOrNull()
            if (pArr != null) {
                for (i in 0 until pArr.length()) {
                    val po = pArr.optJSONObject(i) ?: continue
                    val pid = KruzSupabaseClient.optClean(po, "id") ?: continue
                    fetchedProfiles[pid] = po
                }
            }
        }
        if (activeChatThreadId == cid) {
            val hasUnseenIncoming = rows.any { r ->
                val sUid = KruzSupabaseClient.optClean(r, "sender_id").orEmpty()
                val unsent = !r.isNull("unsent_at") && r.optString("unsent_at").isNotBlank()
                val st = normalizeReceiptStatus(KruzSupabaseClient.optClean(r, "status"))
                myUid.isNotBlank() && sUid != myUid && !unsent && st != "seen"
            }
            if (hasUnseenIncoming) {
                KruzSupabaseClient.markConversationRead(cid)
            }
        }
        val rawById = mutableMapOf<String, org.json.JSONObject>()
        rows.forEach { r -> KruzSupabaseClient.optClean(r, "id")?.let { rawById[it] = r } }

        chats = chats.map { t ->
            if (t.id != cid) return@map t
            val knownMsgBySender = t.messages.filter { it.sender != "me" && !it.senderId.isNullOrBlank() }
                .associateBy { it.senderId!! }
            val nextList = t.messages.toMutableList()
            var changed = false
            for (rec in rows) {
                val mid = KruzSupabaseClient.optClean(rec, "id") ?: continue
                val sUid = KruzSupabaseClient.optClean(rec, "sender_id").orEmpty()
                val isMe = sUid == myUid
                val unsent = !rec.isNull("unsent_at") && rec.optString("unsent_at").isNotBlank()
                val edited = !rec.isNull("edited_at") && rec.optString("edited_at").isNotBlank()
                val rMt = KruzSupabaseClient.optClean(rec, "media_type")
                val rBody = if (unsent) "" else rec.optString("body")
                val isSys = !unsent && isSystemGroupMessage(rMt, rBody)
                val isVn = rec.optBoolean("is_voice_note", false) || rMt.equals("audio", true) || rMt.equals("voice", true)
                val mediaUrl = KruzSupabaseClient.optClean(rec, "media_url")
                val voiceDur = KruzSupabaseClient.optClean(rec, "voice_duration")
                val status = normalizeReceiptStatus(KruzSupabaseClient.optClean(rec, "status"))
                val createdIso = rec.optString("created_at", "")
                val timeStr = createdIso.take(16).substringAfter("T", "now")
                val lp = if (isSys || unsent) null else com.kruz.app.ui.components.KruzLinkPreview.fromJson(rec.optJSONObject("link_preview_json"))
                val replyToId = KruzSupabaseClient.optClean(rec, "reply_to_id")
                val replyRef = replyToId?.let { rid ->
                    val rRaw = rawById[rid]
                    val rExisting = nextList.lastOrNull { it.id == rid }
                    when {
                        rExisting != null -> ReplyRef(
                            author = if (rExisting.sender == "me") "You" else rExisting.senderName ?: "Member",
                            text = if (rExisting.unsent) "Message unsent" else rExisting.text.ifBlank { if (rExisting.isVoiceNote) "Voice note" else "Message" },
                            messageId = rid,
                            authorVerified = rExisting.senderVerified,
                            authorIsOrg = rExisting.senderIsOrg,
                            authorIsGov = rExisting.senderIsGov,
                            authorAffiliatedOrg = rExisting.senderAffiliatedOrg,
                            authorAffiliatedOrgAvatarUrl = rExisting.senderAffiliatedOrgAvatarUrl,
                        )
                        rRaw != null -> {
                            val rSid = KruzSupabaseClient.optClean(rRaw, "sender_id").orEmpty()
                            val rIsMe = rSid == myUid
                            val rProf = fetchedProfiles[rSid]
                            val rKnown = knownMsgBySender[rSid]
                            val rUnsent = !rRaw.isNull("unsent_at") && rRaw.optString("unsent_at").isNotBlank()
                            val rTxt = when {
                                rUnsent -> "Message unsent"
                                rRaw.optString("body").isNotBlank() -> rRaw.optString("body")
                                rRaw.optBoolean("is_voice_note", false) -> "Voice note"
                                KruzSupabaseClient.optClean(rRaw, "media_type") == "sticker" -> "Sticker"
                                KruzSupabaseClient.optClean(rRaw, "media_type") == "video" -> "Video"
                                KruzSupabaseClient.optClean(rRaw, "media_type") == "image" -> "Photo"
                                else -> "Message"
                            }
                            ReplyRef(
                                author = if (rIsMe) "You" else (rKnown?.senderName ?: rProf?.let { KruzSupabaseClient.optClean(it, "display_name") ?: KruzSupabaseClient.optClean(it, "handle") } ?: "Member"),
                                text = rTxt,
                                messageId = rid,
                            )
                        }
                        else -> null
                    }
                }
                val prof = fetchedProfiles[sUid]
                val knownMsg = knownMsgBySender[sUid]
                val sTier = prof?.let { parseTier(KruzSupabaseClient.optClean(it, "account_tier")) } ?: SubscriptionTier.FREE
                val mapped = ChatMessageItem(
                    id = mid,
                    sender = if (isSys) "system" else if (isMe) "me" else "them",
                    senderId = sUid.ifBlank { null },
                    senderName = when {
                        isMe -> userName.ifBlank { "You" }
                        knownMsg != null -> knownMsg.senderName
                        prof != null -> KruzSupabaseClient.optClean(prof, "display_name") ?: KruzSupabaseClient.optClean(prof, "handle")
                        else -> t.name
                    },
                    senderAvatarUrl = when {
                        isMe -> null
                        knownMsg != null -> knownMsg.senderAvatarUrl
                        prof != null -> KruzSupabaseClient.optClean(prof, "avatar_url")
                        else -> if (t.type != "group") t.avatarUrl else null
                    },
                    senderIsSquare = when {
                        isMe -> false
                        knownMsg != null -> knownMsg.senderIsSquare
                        prof != null -> sTier.isOrg && KruzSupabaseClient.optClean(prof, "avatar_shape") == "square"
                        else -> false
                    },
                    senderVerified = when {
                        isMe -> subscriptionTier != SubscriptionTier.FREE
                        knownMsg != null -> knownMsg.senderVerified
                        else -> sTier != SubscriptionTier.FREE
                    },
                    senderIsOrg = if (isMe) subscriptionTier.isOrg else (knownMsg?.senderIsOrg ?: sTier.isOrg),
                    senderIsGov = if (isMe) subscriptionTier.isGov else (knownMsg?.senderIsGov ?: sTier.isGov),
                    senderAffiliatedOrg = if (isMe) userAffiliatedOrg else (knownMsg?.senderAffiliatedOrg ?: prof?.let { KruzSupabaseClient.optClean(it, "affiliated_org") }),
                    senderAffiliatedOrgAvatarUrl = if (isMe) userAffiliatedOrgAvatarUrl else (knownMsg?.senderAffiliatedOrgAvatarUrl ?: prof?.let { KruzSupabaseClient.optClean(it, "affiliated_org_avatar_url") }),
                    text = if (isSys) formatSystemGroupText(rBody, isMe) else rBody,
                    linkPreview = lp,
                    time = timeStr,
                    isVoiceNote = isVn,
                    voiceDuration = voiceDur,
                    mediaUrl = mediaUrl,
                    mediaType = if (isSys) "system" else rMt,
                    attachment = parseChatAttachment(rec.optJSONObject("attachment")),
                    replyTo = replyRef,
                    storyReply = parseStoryReplyAttachment(rec.optJSONObject("story_reply")),
                    edited = edited,
                    unsent = unsent,
                    status = status,
                    createdAtIso = createdIso,
                )

                val ei = nextList.indexOfFirst { it.id == mid }
                if (ei >= 0) {
                    val cur = nextList[ei]
                    val updated = cur.copy(
                        status = maxReceiptStatus(cur.status, status),
                        unsent = unsent || cur.unsent,
                        edited = edited || cur.edited,
                        text = if (unsent) "" else mapped.text,
                        mediaUrl = mediaUrl ?: cur.mediaUrl,
                        mediaType = mapped.mediaType ?: cur.mediaType,
                        attachment = mapped.attachment ?: cur.attachment,
                        isVoiceNote = isVn || cur.isVoiceNote,
                        voiceDuration = voiceDur ?: cur.voiceDuration,
                        createdAtIso = createdIso.ifBlank { cur.createdAtIso },
                        replyTo = mapped.replyTo ?: cur.replyTo,
                        storyReply = mapped.storyReply ?: cur.storyReply,
                        linkPreview = mapped.linkPreview ?: cur.linkPreview,
                    )
                    if (updated != cur) {
                        nextList[ei] = updated
                        changed = true
                    }
                } else {
                    val oi = if (isMe) {
                        nextList.indexOfFirst { m ->
                            m.sender == "me" && m.id.startsWith("m-") && m.isVoiceNote == isVn &&
                                (
                                    (!m.mediaUrl.isNullOrBlank() && m.mediaUrl == mediaUrl) ||
                                        (mapped.text.isNotBlank() && m.text == mapped.text && m.mediaUrl.isNullOrBlank() && mediaUrl.isNullOrBlank())
                                    )
                        }
                    } else -1
                    if (oi >= 0) {
                        val old = nextList[oi]
                        nextList[oi] = mapped.copy(
                            status = maxReceiptStatus(old.status, mapped.status),
                            replyTo = mapped.replyTo ?: old.replyTo,
                        )
                        changed = true
                    } else {
                        nextList.add(mapped)
                        changed = true
                    }
                }
            }
            if (!changed) {
                val promoted = promoteOutgoingReceipts(t.messages)
                if (promoted === t.messages) t else t.copy(messages = promoted)
            } else {
                val sorted = promoteOutgoingReceipts(
                    nextList
                        .distinctBy { it.id }
                        .sortedBy { m -> parseIsoToEpochMs(m.createdAtIso).let { ms -> if (ms > 0L) ms else Long.MAX_VALUE } },
                )
                val last = sorted.lastOrNull()
                t.copy(
                    subtitle = when {
                        last?.unsent == true -> "Message unsent"
                        last?.isVoiceNote == true -> "Voice note (${last.voiceDuration ?: "0:05"})"
                        last?.mediaType == "sticker" || last?.attachment?.kind == "sticker" -> "Sticker"
                        last?.mediaType == "gif" -> "GIF"
                        last?.mediaType == "video" -> if (!last.text.isNullOrBlank()) last.text else "Video"
                        last?.mediaType == "image" -> if (!last.text.isNullOrBlank()) last.text else "Photo"
                        !last?.text.isNullOrBlank() -> com.kruz.app.push.KruzNotificationHelper.sanitizeForInAppDisplay(last!!.text)
                        else -> t.subtitle
                    },
                    lastTime = last?.time ?: t.lastTime,
                    lastActivityAtMs = maxOf(t.lastActivityAtMs, parseIsoToEpochMs(last?.createdAtIso)),
                    messages = sorted,
                )
            }
        }
    }

    LaunchedEffect(activeChatThreadId, authStage, isRobolectric) {
        val cid = activeChatThreadId ?: return@LaunchedEffect
        if (isRobolectric || authStage != null || cid.length != 36) return@LaunchedEffect
        while (true) {
            kotlinx.coroutines.delay(4_000L)
            if (KruzSupabaseClient.isSignedIn) {
                syncConversationMessages(cid, 80)
            }
        }
    }
    LaunchedEffect(activeChatThreadId) {
        com.kruz.app.push.KruzNotificationHelper.activeForegroundConversationId = activeChatThreadId
    }
    LaunchedEffect(typingByConversation.isNotEmpty()) {
        while (typingByConversation.isNotEmpty()) {
            kotlinx.coroutines.delay(1000L)
            val now = System.currentTimeMillis()
            val cleaned = typingByConversation.mapValues { (_, list) -> list.filter { it.expiresAtMs > now } }
                .filterValues { it.isNotEmpty() }
            if (cleaned != typingByConversation) typingByConversation = cleaned
        }
    }
    LaunchedEffect(realtimeClientRef, chats, vibeSessionEvent) {
        realtimeClientRef?.updateActiveFilters(
            conversationIds = chats.map { it.id }.toSet(),
            vibeSessionId = vibeSessionEvent?.let { KruzSupabaseClient.optClean(it, "id") },
        )
    }
    DisposableEffect(authStage, accountSwitchNonce, activeSessionUid, activeSessionToken) {
        val uid = activeSessionUid ?: KruzSupabaseClient.currentUserId
        val tok = activeSessionToken ?: KruzSupabaseClient.accessToken
        if (previewData != null || initialPreviewRoute != null || isRobolectric || authStage != null || uid.isNullOrBlank() || tok.isNullOrBlank()) {
            onDispose { }
        } else {
            com.kruz.app.push.KruzFirebaseMessagingService.trySyncFcmToken(ctx)
            val rt = com.kruz.app.push.KruzRealtimeClient(
                userId = uid,
                accessToken = tok,
                onReconnected = {
                    scope.launch {
                        activeChatThreadId?.takeIf { it.length == 36 }?.let { syncConversationMessages(it, 80) }
                        feedRefreshNonce += 1
                    }
                },
                onNotificationInsert = { rec ->
                    val nId = KruzSupabaseClient.optClean(rec, "id") ?: return@KruzRealtimeClient
                    if (nId == lastNotifId) return@KruzRealtimeClient
                    lastNotifId = nId
                    val rawKind = (KruzSupabaseClient.optClean(rec, "kind") ?: "social").lowercase()
                    val rawTitle = KruzSupabaseClient.optClean(rec, "title") ?: "Kruz"
                    val rawBody = KruzSupabaseClient.optClean(rec, "body").orEmpty()
                    val rawTab = KruzSupabaseClient.optClean(rec, "target_tab")
                    val rawPostId = KruzSupabaseClient.optClean(rec, "target_post_id")
                    val rawConvId = KruzSupabaseClient.optClean(rec, "target_conversation_id")
                    val rawCommSlug = KruzSupabaseClient.optClean(rec, "target_community_slug")
                    val rawMeta = rec.optJSONObject("metadata")
                    val rawHandle = rawMeta?.let {
                        KruzSupabaseClient.optClean(it, "visitor_handle")
                            ?: KruzSupabaseClient.optClean(it, "follower_handle")
                    }.orEmpty()
                    val rawPostMediaUrl = rawMeta?.let { KruzSupabaseClient.optClean(it, "post_media_url") }
                    val rawPostMediaCount = rawMeta?.optInt("post_media_count", 0) ?: 0
                    val rawPostMediaIsVideo = rawMeta?.optBoolean("post_media_is_video", false) == true
                    val rawStickerUrl = rawMeta?.let { KruzSupabaseClient.optClean(it, "sticker_url") }
                    val rawMediaType = rawMeta?.let { KruzSupabaseClient.optClean(it, "media_type") }
                    val rawCustomEmojiUrl = rawMeta?.let { KruzSupabaseClient.optClean(it, "custom_emoji_url") }
                    val rawCeId = rawMeta?.let { KruzSupabaseClient.optClean(it, "custom_emoji_id") }
                    if (!rawCeId.isNullOrBlank() && !rawCustomEmojiUrl.isNullOrBlank()) {
                        com.kruz.app.ui.components.KruzCustomEmojiRegistry.registerLocal(
                            com.kruz.app.model.CustomEmojiItem(
                                id = rawCeId,
                                shortcode = rawMeta.let { KruzSupabaseClient.optClean(it, "custom_emoji_shortcode") }.orEmpty().ifBlank { "emoji" },
                                imageUrl = rawCustomEmojiUrl,
                                isAnimated = rawMeta.optBoolean("custom_emoji_animated", false),
                                creatorId = "",
                            ),
                        )
                    }
                    val isSecurityAlert = rawKind == "login_alert"
                    if (isSecurityAlert || (notifPrefs.pushEnabled && notifPrefs.allowsKind(rawKind))) {
                        val instantItem = NotificationItem(
                            id = nId,
                            type = rawKind,
                            category = when (rawKind) {
                                "profile_visit" -> "visit"
                                "mention", "quote" -> "mention"
                                "reply", "comment", "comment_reply" -> "reply"
                                "follow" -> "follow"
                                "space", "live" -> "space"
                                "post", "suggested_post", "suggested", "community_post", "campus", "community_join" -> "campus"
                                "tip", "transfer", "subscribe", "market_trade", "withdrawal", "kz_reward" -> "wallet"
                                "verification", "affiliate", "account", "login_alert", "system" -> "account"
                                "message", "message_reaction", "pinned_message", "group_join", "call", "vibe" -> "chat"
                                else -> "social"
                            },
                            actorName = rawTitle.ifBlank { "Kruz" },
                            actorHandle = rawHandle,
                            actorInitials = rawTitle.take(1).uppercase().ifBlank { "K" },
                            accentHex = 0xFFFF4F04,
                            title = rawTitle,
                            body = rawBody,
                            timeAgo = "now",
                            read = false,
                            targetTab = rawTab,
                            targetPostId = rawPostId,
                            targetCommentId = rawMeta?.let { KruzSupabaseClient.optClean(it, "comment_id") },
                            targetConversationId = rawConvId,
                            targetCommunitySlug = rawCommSlug,
                            targetDraftId = rawMeta?.let {
                                KruzSupabaseClient.optClean(it, "draft_id") ?: KruzSupabaseClient.optClean(it, "target_draft_id")
                            },
                            metadataJson = rawMeta,
                            postMediaUrl = rawPostMediaUrl,
                            postMediaCount = rawPostMediaCount,
                            postMediaIsVideo = rawPostMediaIsVideo,
                            stickerUrl = rawStickerUrl,
                            mediaType = rawMediaType,
                            customEmojiUrl = rawCustomEmojiUrl,
                        )
                        liveNotifBanner = instantItem
                        scope.launch {
                            delay(4200)
                            if (liveNotifBanner?.id == nId) liveNotifBanner = null
                        }
                    }
                    scope.launch {
                        val nArr = KruzSupabaseClient.fetchNotifications(60)
                        val parsed = parseNotificationRows(nArr)
                        if (parsed.isNotEmpty()) notifications = parsed
                        val enriched = parsed.firstOrNull { it.id == nId }
                        if (enriched != null && liveNotifBanner?.id == nId) {
                            liveNotifBanner = enriched
                        }
                        if (rawKind != "call" &&
                            (isSecurityAlert || (notifPrefs.pushEnabled && notifPrefs.allowsKind(rawKind))) &&
                            com.kruz.app.push.KruzNotificationHelper.shouldShowNotification(nId)
                        ) {
                            val dataMap = buildMap<String, String> {
                                put("notification_id", nId)
                                put("kind", rawKind)
                                put("title", enriched?.title ?: rawTitle)
                                put("body", enriched?.body ?: rawBody)
                                put("channel", com.kruz.app.push.KruzNotificationHelper.channelForKind(rawKind))
                                (enriched?.targetTab ?: rawTab)?.takeIf { it.isNotBlank() }?.let { put("target_tab", it) }
                                (enriched?.targetPostId ?: rawPostId)?.takeIf { it.isNotBlank() }?.let {
                                    put("target_post_id", it)
                                    put("post_id", it)
                                }
                                (enriched?.targetConversationId ?: rawConvId)?.takeIf { it.isNotBlank() }?.let {
                                    put("target_conversation_id", it)
                                    put("conversation_id", it)
                                }
                                (enriched?.targetCommunitySlug ?: rawCommSlug)?.takeIf { it.isNotBlank() }?.let {
                                    put("target_community_slug", it)
                                    put("community_slug", it)
                                }
                                (enriched?.actorHandle ?: rawHandle).takeIf { it.isNotBlank() }?.let { put("actor_handle", it) }
                                enriched?.actorName?.takeIf { it.isNotBlank() }?.let { put("actor_name", it) }
                                enriched?.actorAvatarUrl?.takeIf { it.isNotBlank() }?.let { put("actor_avatar_url", it) }
                                if (enriched?.actorIsSquare == true) put("actor_is_square", "true")
                                (enriched?.postMediaUrl ?: rawPostMediaUrl)?.takeIf { it.isNotBlank() }?.let {
                                    put("post_media_url", it)
                                    put("post_media_count", (enriched?.postMediaCount?.takeIf { c -> c > 0 } ?: rawPostMediaCount.coerceAtLeast(1)).toString())
                                    put("post_media_is_video", (enriched?.postMediaIsVideo ?: rawPostMediaIsVideo).toString())
                                }
                                (enriched?.stickerUrl ?: rawStickerUrl)?.takeIf { it.isNotBlank() }?.let { put("sticker_url", it) }
                                (enriched?.mediaType ?: rawMediaType)?.takeIf { it.isNotBlank() }?.let { put("media_type", it) }
                                (enriched?.customEmojiUrl ?: rawCustomEmojiUrl)?.takeIf { it.isNotBlank() }?.let { put("custom_emoji_url", it) }
                                rawMeta?.keys()?.forEach { mk ->
                                    val mv = rawMeta.opt(mk)
                                    if (mv != null && mv != JSONObject.NULL) {
                                        val s = mv.toString()
                                        if (s.isNotBlank() && !s.equals("null", ignoreCase = true)) put(mk, s)
                                    }
                                }
                            }
                            com.kruz.app.push.KruzNotificationHelper.showRichNotification(ctx, dataMap)
                        }
                    }
                },
                onMessageInsert = { rec ->
                    val cid = KruzSupabaseClient.optClean(rec, "conversation_id") ?: return@KruzRealtimeClient
                    val msgId = KruzSupabaseClient.optClean(rec, "id") ?: return@KruzRealtimeClient
                    val sUid = KruzSupabaseClient.optClean(rec, "sender_id").orEmpty()
                    if (chats.any { it.id == cid }) {
                        val existingChat = chats.firstOrNull { it.id == cid }
                        if (existingChat != null && existingChat.messages.any { it.id == msgId }) {
                            return@KruzRealtimeClient
                        }
                        scope.launch {
                            val isMe = sUid == uid
                            val knownMsg = existingChat?.messages?.lastOrNull { !isMe && it.senderId == sUid }
                            val fetchedProf = if (!isMe && sUid.isNotBlank() && knownMsg == null) {
                                KruzSupabaseClient.fetchProfilesByIds(listOf(sUid)).optJSONObject(0)
                            } else null
                            val sTier = fetchedProf?.let { parseTier(KruzSupabaseClient.optClean(it, "account_tier")) } ?: SubscriptionTier.FREE
                            val unsent = !rec.isNull("unsent_at") && rec.optString("unsent_at").isNotBlank()
                            val rMt = KruzSupabaseClient.optClean(rec, "media_type")
                            val rBody = if (unsent) "" else rec.optString("body")
                            val isSys = !unsent && isSystemGroupMessage(rMt, rBody)
                            val replyToId = KruzSupabaseClient.optClean(rec, "reply_to_id")
                            val replyMsg = replyToId?.let { rid -> existingChat?.messages?.lastOrNull { it.id == rid } }
                            val replyRef = if (replyMsg != null && replyToId != null) {
                                ReplyRef(
                                    author = if (replyMsg.sender == "me") "You" else replyMsg.senderName ?: "Member",
                                    text = replyMsg.text.ifBlank { "Message" },
                                    messageId = replyToId,
                                    authorVerified = replyMsg.senderVerified,
                                    authorIsOrg = replyMsg.senderIsOrg,
                                    authorIsGov = replyMsg.senderIsGov,
                                    authorAffiliatedOrg = replyMsg.senderAffiliatedOrg,
                                    authorAffiliatedOrgAvatarUrl = replyMsg.senderAffiliatedOrgAvatarUrl,
                                )
                            } else null
                            val newMsg = ChatMessageItem(
                                id = msgId,
                                sender = if (isSys) "system" else if (isMe) "me" else "them",
                                senderId = sUid.ifBlank { null },
                                senderName = when {
                                    isMe -> userName.ifBlank { "You" }
                                    knownMsg != null -> knownMsg.senderName
                                    else -> fetchedProf?.let { KruzSupabaseClient.optClean(it, "display_name") ?: KruzSupabaseClient.optClean(it, "handle") }
                                },
                                senderAvatarUrl = when {
                                    isMe -> null
                                    knownMsg != null -> knownMsg.senderAvatarUrl
                                    else -> fetchedProf?.let { KruzSupabaseClient.optClean(it, "avatar_url") }
                                },
                                senderIsSquare = when {
                                    isMe -> false
                                    knownMsg != null -> knownMsg.senderIsSquare
                                    else -> sTier.isOrg && fetchedProf?.let { KruzSupabaseClient.optClean(it, "avatar_shape") } == "square"
                                },
                                senderVerified = when {
                                    isMe -> subscriptionTier != SubscriptionTier.FREE
                                    knownMsg != null -> knownMsg.senderVerified
                                    else -> sTier != SubscriptionTier.FREE
                                },
                                senderIsOrg = if (isMe) subscriptionTier.isOrg else (knownMsg?.senderIsOrg ?: sTier.isOrg),
                                senderIsGov = if (isMe) subscriptionTier.isGov else (knownMsg?.senderIsGov ?: sTier.isGov),
                                senderAffiliatedOrg = if (isMe) userAffiliatedOrg else (knownMsg?.senderAffiliatedOrg ?: fetchedProf?.let { KruzSupabaseClient.optClean(it, "affiliated_org") }),
                                senderAffiliatedOrgAvatarUrl = if (isMe) userAffiliatedOrgAvatarUrl else (knownMsg?.senderAffiliatedOrgAvatarUrl ?: fetchedProf?.let { KruzSupabaseClient.optClean(it, "affiliated_org_avatar_url") }),
                                text = if (isSys) formatSystemGroupText(rBody, isMe) else rBody,
                                linkPreview = if (isSys || unsent) null else com.kruz.app.ui.components.KruzLinkPreview.fromJson(rec.optJSONObject("link_preview_json")),
                                time = rec.optString("created_at").take(16).substringAfter("T", "now"),
                                isVoiceNote = rec.optBoolean("is_voice_note", false) || rMt.equals("audio", true) || rMt.equals("voice", true),
                                voiceDuration = KruzSupabaseClient.optClean(rec, "voice_duration"),
                                mediaUrl = KruzSupabaseClient.optClean(rec, "media_url"),
                                mediaType = if (isSys) "system" else rMt,
                                attachment = parseChatAttachment(rec.optJSONObject("attachment")),
                                replyTo = replyRef,
                                storyReply = parseStoryReplyAttachment(rec.optJSONObject("story_reply")),
                                edited = !rec.isNull("edited_at") && rec.optString("edited_at").isNotBlank(),
                                unsent = unsent,
                                status = rec.optString("status", "sent"),
                                createdAtIso = rec.optString("created_at", ""),
                            )
                            if (!isMe) {
                                com.kruz.app.push.KruzNotificationHelper.cancelTypingNotification(ctx, cid)
                                val rest = typingByConversation[cid].orEmpty().filterNot { it.userId == sUid }
                                typingByConversation = if (rest.isEmpty()) typingByConversation - cid else typingByConversation + (cid to rest)
                                if (activeChatThreadId == cid && KruzSupabaseClient.isSignedIn) {
                                    scope.launch { KruzSupabaseClient.markConversationRead(cid) }
                                } else if (cid.length == 36 && KruzSupabaseClient.isSignedIn) {
                                    scope.launch { KruzSupabaseClient.markConversationDelivered(cid) }
                                }
                            }
                            chats = chats.map { t ->
                                if (t.id != cid || t.messages.any { it.id == msgId }) t
                                else {
                                    val optIdx = if (isMe) {
                                        t.messages.indexOfFirst { m ->
                                            m.sender == "me" && m.id.startsWith("m-") && m.isVoiceNote == newMsg.isVoiceNote &&
                                                (
                                                    (!m.mediaUrl.isNullOrBlank() && m.mediaUrl == newMsg.mediaUrl) ||
                                                        (newMsg.text.isNotBlank() && m.text == newMsg.text && m.mediaUrl.isNullOrBlank() && newMsg.mediaUrl.isNullOrBlank())
                                                    )
                                        }
                                    } else -1
                                    val updatedMsgs = if (optIdx >= 0) {
                                        t.messages.mapIndexed { idx, m ->
                                            if (idx == optIdx) newMsg.copy(
                                                status = maxReceiptStatus(m.status, newMsg.status),
                                                replyTo = newMsg.replyTo ?: m.replyTo,
                                            ) else m
                                        }
                                    } else {
                                        t.messages + newMsg
                                    }
                                    t.copy(
                                        unread = if (isMe || activeChatThreadId == cid) t.unread else t.unread + 1,
                                        subtitle = when {
                                            unsent -> "Message unsent"
                                            newMsg.isVoiceNote -> "Voice note (${newMsg.voiceDuration ?: "0:05"})"
                                            newMsg.mediaType == "sticker" || newMsg.attachment?.kind == "sticker" -> "Sticker"
                                            newMsg.mediaType == "gif" -> "GIF"
                                            newMsg.mediaType == "video" -> if (newMsg.text.isNotBlank()) newMsg.text else "Video"
                                            newMsg.mediaType == "image" -> if (newMsg.text.isNotBlank()) newMsg.text else "Photo"
                                            newMsg.text.isNotBlank() -> com.kruz.app.push.KruzNotificationHelper.sanitizeForInAppDisplay(newMsg.text)
                                            else -> t.subtitle
                                        },
                                        lastTime = newMsg.time,
                                        lastActivityAtMs = maxOf(t.lastActivityAtMs, parseIsoToEpochMs(newMsg.createdAtIso), System.currentTimeMillis()),
                                        messages = promoteOutgoingReceipts(updatedMsgs),
                                    )
                                }
                            }
                        }
                    } else {
                        // Newly started DM/group or voice note not yet in local list — trigger refresh
                        if (sUid != uid) com.kruz.app.push.KruzNotificationHelper.cancelTypingNotification(ctx, cid)
                        feedRefreshNonce += 1
                    }
                },
                onMessageUpdate = { rec ->
                    val cid = KruzSupabaseClient.optClean(rec, "conversation_id") ?: return@KruzRealtimeClient
                    val msgId = KruzSupabaseClient.optClean(rec, "id") ?: return@KruzRealtimeClient
                    val nextStatus = KruzSupabaseClient.optClean(rec, "status")
                    val unsent = !rec.isNull("unsent_at") && rec.optString("unsent_at").isNotBlank()
                    val edited = !rec.isNull("edited_at") && rec.optString("edited_at").isNotBlank()
                    val nextBody = if (unsent) "" else KruzSupabaseClient.optClean(rec, "body")
                    var anyChanged = false
                    val nextChats = chats.map { t ->
                        if (t.id != cid) t
                        else {
                            var threadChanged = false
                            val updated = t.messages.map { m ->
                                if (m.id != msgId) m
                                else {
                                    val nextM = m.copy(
                                        status = if (nextStatus != null) maxReceiptStatus(m.status, nextStatus) else m.status,
                                        unsent = unsent || m.unsent,
                                        edited = edited || m.edited,
                                        text = nextBody ?: m.text,
                                    )
                                    if (nextM != m) threadChanged = true
                                    nextM
                                }
                            }
                            if (!threadChanged) t
                            else {
                                val promoted = promoteOutgoingReceipts(updated)
                                anyChanged = true
                                t.copy(messages = promoted)
                            }
                        }
                    }
                    if (anyChanged) chats = nextChats
                },
                onTypingEvent = { payload ->
                    val cid = KruzSupabaseClient.optClean(payload, "conversation_id") ?: return@KruzRealtimeClient
                    val sUid = KruzSupabaseClient.optClean(payload, "user_id") ?: return@KruzRealtimeClient
                    if (sUid == uid) return@KruzRealtimeClient
                    val isTyping = payload.optBoolean("is_typing", false)
                    val cur = typingByConversation[cid].orEmpty().filterNot { it.userId == sUid }
                    typingByConversation = if (!isTyping) {
                        if (cur.isEmpty()) typingByConversation - cid else typingByConversation + (cid to cur)
                    } else {
                        val info = com.kruz.app.model.TypingUserInfo(
                            userId = sUid,
                            name = KruzSupabaseClient.optClean(payload, "name") ?: KruzSupabaseClient.optClean(payload, "handle") ?: "Someone",
                            handle = KruzSupabaseClient.optClean(payload, "handle").orEmpty().removePrefix("@"),
                            avatarUrl = KruzSupabaseClient.optClean(payload, "avatar_url"),
                            expiresAtMs = System.currentTimeMillis() + 5500L,
                        )
                        typingByConversation + (cid to (cur + info))
                    }
                },
                onCallChange = {
                    scope.launch {
                        val liveCalls = parseCallRecords(KruzSupabaseClient.listMyCalls())
                        myCalls = liveCalls
                        val ringing = liveCalls.firstOrNull { it.myStatus == "ringing" && it.status != "ended" }
                        if (ringing != null && activeCall == null) {
                            incomingCall = ringing
                        } else if (ringing == null && incomingCall != null && activeCall == null) {
                            incomingCall = null
                            com.kruz.app.push.KruzIncomingCallService.stop(ctx)
                        }
                    }
                },
                onProfileChange = {
                    scope.launch {
                        val pArr = KruzSupabaseClient.fetchTable("profiles", "id=eq.$uid&limit=1")
                        pArr.optJSONObject(0)?.let { row ->
                            val tRaw = KruzSupabaseClient.optClean(row, "account_tier") ?: "free"
                            subscriptionTier = parseTier(tRaw)
                            userAffiliatedOrg = KruzSupabaseClient.optClean(row, "affiliated_org")
                            userAffiliatedOrgAvatarUrl = KruzSupabaseClient.optClean(row, "affiliated_org_avatar_url")
                            followersCount = row.optInt("followers_count", followersCount)
                            followingCount = row.optInt("following_count", followingCount)
                        }
                    }
                },
                onVibeSessionChange = { rec ->
                    vibeSessionEvent = rec
                    vibeSessionNonce += 1
                },
                onVibeMessageInsert = { rec ->
                    vibeMessageEvent = rec
                    vibeMessageNonce += 1
                },
            )
            rt.updateActiveFilters(
                conversationIds = chats.map { it.id }.toSet(),
                vibeSessionId = vibeSessionEvent?.let { KruzSupabaseClient.optClean(it, "id") },
            )
            realtimeClientRef = rt
            rt.start()
            scope.launch {
                runCatching { com.kruz.app.ui.components.KruzCustomEmojiRegistry.refresh() }
                runCatching {
                    val hubRows = KruzSupabaseClient.fetchPostMarketsHub(40)
                    if (hubRows.isNotEmpty()) {
                        val hydrated = hubRows.mapNotNull { row ->
                            val pid = KruzSupabaseClient.optClean(row, "post_id") ?: return@mapNotNull null
                            val supply = row.optDouble("shares_supply", 0.0)
                            val spot = row.optDouble("spot_kz", 1.0 + 0.04 * supply)
                            val tierRaw = KruzSupabaseClient.optClean(row, "author_tier") ?: "free"
                            val aTier = parseTier(tierRaw)
                            val aHandle = KruzSupabaseClient.optClean(row, "author_handle") ?: "kruz_user"
                            val aName = KruzSupabaseClient.optClean(row, "author_name") ?: aHandle
                            val initials = aName.split(" ")
                                .mapNotNull { it.firstOrNull() }
                                .joinToString("")
                                .take(2)
                                .uppercase()
                                .ifBlank { "K" }
                            val rawKind = (KruzSupabaseClient.optClean(row, "post_kind") ?: "pulse").lowercase()
                            val parsedKind = when (rawKind) {
                                "squad" -> "squad"
                                "reel" -> "reel"
                                else -> "pulse"
                            }
                            val rawMediaArr = row.optJSONArray("media_json")
                            val parsedMedia = buildList {
                                if (rawMediaArr != null) {
                                    for (mi in 0 until rawMediaArr.length()) {
                                        val mo = rawMediaArr.optJSONObject(mi) ?: continue
                                        val u = KruzSupabaseClient.optClean(mo, "url") ?: continue
                                        val th = KruzSupabaseClient.optClean(mo, "thumbnail_url")
                                            ?: KruzSupabaseClient.optClean(mo, "poster_url")
                                            ?: KruzSupabaseClient.optClean(mo, "cover_url")
                                        val isVid = mo.optString("type").equals("video", ignoreCase = true) ||
                                            Regex("\\.(mp4|mov|webm|mkv|m4v)(\\?|$)", RegexOption.IGNORE_CASE).containsMatchIn(u)
                                        val dur = KruzSupabaseClient.optClean(mo, "duration_label").orEmpty()
                                        add(
                                            PostMediaItem(
                                                url = u,
                                                thumbnailUrl = th,
                                                isVideo = isVid,
                                                durationLabel = dur,
                                            ),
                                        )
                                    }
                                }
                            }
                            val firstM = parsedMedia.firstOrNull()
                            val fallbackUrl = KruzSupabaseClient.optClean(row, "media_url")
                            val snippet = (KruzSupabaseClient.optClean(row, "post_snippet")
                                ?: KruzSupabaseClient.optClean(row, "snippet")
                                ?: KruzSupabaseClient.optClean(row, "body")).orEmpty()
                            PostMarketAssetItem(
                                id = "pm-$pid",
                                ticker = KruzSupabaseClient.optClean(row, "ticker") ?: ("$" + aHandle.uppercase().take(6).ifBlank { "KRUZ" }),
                                postSnippet = snippet,
                                authorName = aName,
                                authorHandle = aHandle,
                                authorInitials = initials,
                                authorAvatarUrl = KruzSupabaseClient.optClean(row, "author_avatar_url"),
                                authorIsSquare = aTier.isOrg && (KruzSupabaseClient.optClean(row, "author_avatar_shape") == "square"),
                                authorColorHex = 0xFF2E323B,
                                authorTier = aTier,
                                affiliatedOrg = KruzSupabaseClient.optClean(row, "affiliated_org"),
                                affiliatedOrgAvatarUrl = KruzSupabaseClient.optClean(row, "affiliated_org_avatar_url"),
                                campus = KruzSupabaseClient.optClean(row, "campus") ?: campus,
                                sharesSupply = supply,
                                heatScore = row.optInt("heat_score", 0),
                                ageHours = row.optDouble("age_hours", 1.0),
                                priceFloorKz = row.optDouble("price_floor_kz", 0.10),
                                change24hPct = row.optDouble("change_24h_pct", 0.0),
                                volumeKz = row.optDouble("volume_kz", 0.0),
                                holders = row.optInt("holders_count", 0),
                                ownedShares = row.optDouble("owned_shares", 0.0),
                                avgEntryKz = row.optDouble("avg_entry_kz", 0.0),
                                sparkline = run {
                                    val spArr = row.optJSONArray("sparkline_json")
                                    if (spArr != null && spArr.length() >= 2) {
                                        buildList {
                                            for (si in 0 until spArr.length()) {
                                                val v = spArr.optDouble(si, Double.NaN)
                                                if (!v.isNaN() && v.isFinite()) add(v.toFloat())
                                            }
                                        }
                                    } else {
                                        listOf(1.0f, spot.toFloat())
                                    }
                                },
                                views = row.optInt("views_count", 0),
                                category = KruzSupabaseClient.optClean(row, "category") ?: "trending",
                                mediaUrl = firstM?.url ?: fallbackUrl,
                                mediaItems = parsedMedia,
                                thumbnailUrl = firstM?.thumbnailUrl,
                                mediaCount = parsedMedia.size,
                                isVideo = firstM?.isVideo == true || parsedKind == "reel",
                                videoDurationLabel = firstM?.durationLabel.orEmpty(),
                                postKind = parsedKind,
                            )
                        }
                        if (hydrated.isNotEmpty()) marketAssets = hydrated
                    }
                }
            }
            onDispose {
                if (realtimeClientRef === rt) realtimeClientRef = null
                rt.stop()
            }
        }
    }

    fun handleTradeMarket(assetId: String, side: String, shares: Double, kzDelta: Double, newSupply: Double) {
        val rawPostId = assetId.removePrefix("pm-")
        val asset = marketAssets.find { it.id == assetId }
        if (!isRobolectric && KruzSupabaseClient.isSignedIn && rawPostId.length == 36) {
            scope.launch {
                val idemKey = "and-${KruzSupabaseClient.currentUserId}-$rawPostId-${System.currentTimeMillis()}"
                KruzSupabaseClient.executeKzTradeV2(
                    postId = rawPostId,
                    side = side,
                    amountKz = if (side == "buy") kotlin.math.abs(kzDelta) else null,
                    sharesToSell = if (side == "sell") shares else null,
                    idempotencyKey = idemKey,
                ).onSuccess { res ->
                    val newBal = res.optDouble("new_balance_kz", kzBalance)
                    val ownedSh = res.optDouble("owned_shares", 0.0)
                    val holders = res.optInt("holders_count", 0)
                    val authSupply = res.optDouble("shares_supply", newSupply)
                    val authVol = res.optDouble("volume_kz", (asset?.volumeKz ?: 0.0) + kotlin.math.abs(kzDelta))
                    val authAvg = res.optDouble("avg_entry_kz", asset?.avgEntryKz ?: 0.0)
                    val spotAfter = res.optDouble("spot_after_kz", 1.0 + 0.04 * authSupply)
                    kzBalance = newBal
                    marketAssets = marketAssets.map { a ->
                        if (a.id != assetId) a
                        else a.copy(
                            sharesSupply = authSupply,
                            volumeKz = authVol,
                            ownedShares = ownedSh,
                            avgEntryKz = authAvg,
                            holders = holders,
                            sparkline = (a.sparkline + spotAfter.toFloat()).takeLast(30),
                        )
                    }
                    walletTxs = listOf(
                        WalletTransactionItem(
                            id = "wt-${System.currentTimeMillis()}",
                            title = "${if (side == "buy") "Bought" else "Sold"} ${asset?.authorName?.ifBlank { "@${asset.authorHandle}" } ?: "Post"} (${String.format("%.2f", res.optDouble("shares", shares))} sh)",
                            subtitle = "Verified ledger #${res.optLong("seq_no", 1)}",
                            amountKz = kzDelta,
                            category = "market",
                            timeAgo = "now",
                        ),
                    ) + walletTxs
                    showToast("Trade committed · #${res.optLong("seq_no", 1)}")
                }.onFailure { err ->
                    showToast(err.message ?: "Trade rejected by server")
                }
            }
            return
        }
        marketAssets = marketAssets.map { a ->
            if (a.id != assetId) a
            else a.copy(
                sharesSupply = newSupply,
                volumeKz = a.volumeKz + kotlin.math.abs(kzDelta),
                ownedShares = if (side == "buy") a.ownedShares + shares else (a.ownedShares - shares).coerceAtLeast(0.0),
                avgEntryKz = if (side == "buy" && a.ownedShares == 0.0) kotlin.math.abs(kzDelta) / shares.coerceAtLeast(0.01) else a.avgEntryKz,
            )
        }
        kzBalance = (kzBalance + kzDelta).coerceAtLeast(0.0)
        walletTxs = listOf(
            WalletTransactionItem(
                id = "wt-${System.currentTimeMillis()}",
                title = "${if (side == "buy") "Bought" else "Sold"} ${asset?.authorName?.ifBlank { "@${asset.authorHandle}" } ?: "Post"} (${String.format("%.2f", shares)} sh)",
                subtitle = "Post Market · Non-cash KZ",
                amountKz = kzDelta,
                category = "market",
                timeAgo = "now",
            ),
        ) + walletTxs
    }

    fun handleSendTraderChat(assetId: String, text: String) {
        marketAssets = marketAssets.map { a ->
            if (a.id != assetId) a
            else a.copy(
                traderChat = a.traderChat + MarketTraderMessageItem(
                    id = "tc-${System.currentTimeMillis()}",
                    author = userName.ifBlank { "You" },
                    handle = selfHandle.ifBlank { "you" },
                    initials = userName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).ifBlank { "K" },
                    avatarRes = userAvatarRes,
                    avatarUrl = userAvatarUrl,
                    isSquareAvatar = isSquareAvatar,
                    colorHex = 0xFF2E323B,
                    text = text,
                    time = "now",
                    shares = a.ownedShares,
                    pnlPct = 0,
                ),
            )
        }
    }

    fun openMarketForPulsePost(post: PulsePostItem) {
        val firstMedia = post.effectiveMedia.firstOrNull()
        val aTier = when {
            post.isGov -> SubscriptionTier.GOV_SCHOOL
            post.isSquareAvatar -> SubscriptionTier.ORG_STARTER
            post.verified -> SubscriptionTier.PREMIUM
            else -> SubscriptionTier.FREE
        }
        val existing = marketAssets.find { it.id == "pm-${post.id}" || it.id == post.id }
        if (existing != null) {
            val refreshed = existing.copy(
                postSnippet = post.body,
                authorName = post.authorName,
                authorHandle = post.handle,
                authorInitials = post.initials,
                authorAvatarRes = post.avatarRes ?: existing.authorAvatarRes,
                authorAvatarUrl = post.avatarUrl ?: existing.authorAvatarUrl,
                authorIsSquare = aTier.isOrg && post.isSquareAvatar,
                authorColorHex = post.accentHex,
                authorTier = aTier,
                affiliatedOrg = post.affiliatedOrg,
                affiliatedOrgAvatarUrl = post.affiliatedOrgAvatarUrl,
                views = maxOf(existing.views, post.views),
                mediaRes = firstMedia?.resId,
                mediaUrl = firstMedia?.url,
                mediaItems = post.effectiveMedia,
                thumbnailUrl = firstMedia?.thumbnailUrl,
                mediaCount = post.effectiveMedia.size,
                isVideo = firstMedia?.isVideo == true,
                videoDurationLabel = firstMedia?.durationLabel.orEmpty(),
                postKind = "pulse",
            )
            marketAssets = marketAssets.map { if (it.id == existing.id) refreshed else it }
            openMarketAssetId = refreshed.id
            return
        }
        val newAsset = PostMarketAssetItem(
            id = "pm-${post.id}",
            ticker = post.handle.uppercase().take(4).ifEmpty { "POST" },
            postSnippet = post.body,
            authorName = post.authorName,
            authorHandle = post.handle,
            authorInitials = post.initials,
            authorAvatarRes = post.avatarRes,
            authorAvatarUrl = post.avatarUrl,
            authorIsSquare = aTier.isOrg && post.isSquareAvatar,
            authorColorHex = post.accentHex,
            authorTier = aTier,
            affiliatedOrg = post.affiliatedOrg,
            affiliatedOrgAvatarUrl = post.affiliatedOrgAvatarUrl,
            campus = post.campus,
            sharesSupply = 0.0,
            heatScore = 0,
            ageHours = 0.0,
            priceFloorKz = 0.10,
            change24hPct = 0.0,
            volumeKz = 0.0,
            holders = 0,
            ownedShares = 0.0,
            avgEntryKz = 0.0,
            sparkline = emptyList(),
            views = post.views,
            category = "campus",
            mediaRes = firstMedia?.resId,
            mediaUrl = firstMedia?.url,
            mediaItems = post.effectiveMedia,
            thumbnailUrl = firstMedia?.thumbnailUrl,
            mediaCount = post.effectiveMedia.size,
            isVideo = firstMedia?.isVideo == true,
            videoDurationLabel = firstMedia?.durationLabel.orEmpty(),
            postKind = "pulse",
            traderChat = emptyList(),
        )
        marketAssets = listOf(newAsset) + marketAssets
        openMarketAssetId = newAsset.id
    }

    fun openMarketForSquadThread(sq: SquadThreadItem) {
        val firstMedia = sq.effectiveMedia.firstOrNull()
        val aTier = when {
            sq.anonymousMask -> SubscriptionTier.FREE
            sq.authorIsGov -> SubscriptionTier.GOV_SCHOOL
            sq.authorIsSquare -> SubscriptionTier.ORG_STARTER
            sq.authorVerified -> SubscriptionTier.PREMIUM
            else -> SubscriptionTier.FREE
        }
        val authorClean = sq.author.removePrefix("u/").removePrefix("@")
        val knownProfPost = if (!sq.anonymousMask) posts.firstOrNull { it.handle.equals(authorClean, ignoreCase = true) } else null
        val resolvedTier = if (!sq.anonymousMask && aTier == SubscriptionTier.FREE && knownProfPost != null) {
            when {
                knownProfPost.isGov -> SubscriptionTier.GOV_SCHOOL
                knownProfPost.isSquareAvatar -> SubscriptionTier.ORG_STARTER
                knownProfPost.verified -> SubscriptionTier.PREMIUM
                else -> SubscriptionTier.FREE
            }
        } else aTier
        val resolvedSnippet = if (sq.body.isNotBlank()) "${sq.title}\n${sq.body}" else sq.title
        val existing = marketAssets.find { it.id == "pm-${sq.id}" }
        if (existing != null) {
            val refreshed = existing.copy(
                postSnippet = resolvedSnippet,
                authorName = if (sq.anonymousMask) "Anonymous" else (knownProfPost?.authorName ?: authorClean),
                authorHandle = if (sq.anonymousMask) "anonymous" else authorClean,
                authorInitials = if (sq.anonymousMask) "AN" else authorClean.take(2).uppercase(),
                authorAvatarRes = if (sq.anonymousMask) null else (knownProfPost?.avatarRes ?: existing.authorAvatarRes),
                authorAvatarUrl = if (sq.anonymousMask) null else (sq.authorAvatarUrl ?: knownProfPost?.avatarUrl ?: existing.authorAvatarUrl),
                authorIsSquare = !sq.anonymousMask && resolvedTier.isOrg && (sq.authorIsSquare || knownProfPost?.isSquareAvatar == true),
                authorColorHex = if (sq.anonymousMask) 0xFF2E323B else (knownProfPost?.accentHex ?: sq.communityBg),
                authorTier = resolvedTier,
                affiliatedOrg = if (sq.anonymousMask) null else (sq.affiliatedOrg ?: knownProfPost?.affiliatedOrg),
                affiliatedOrgAvatarUrl = if (sq.anonymousMask) null else (sq.affiliatedOrgAvatarUrl ?: knownProfPost?.affiliatedOrgAvatarUrl),
                mediaRes = firstMedia?.resId,
                mediaUrl = firstMedia?.url,
                mediaItems = sq.effectiveMedia,
                thumbnailUrl = firstMedia?.thumbnailUrl,
                mediaCount = sq.effectiveMedia.size,
                isVideo = firstMedia?.isVideo == true,
                videoDurationLabel = firstMedia?.durationLabel.orEmpty(),
                postKind = "squad",
            )
            marketAssets = marketAssets.map { if (it.id == existing.id) refreshed else it }
            openMarketAssetId = refreshed.id
            return
        }
        val newAsset = PostMarketAssetItem(
            id = "pm-${sq.id}",
            ticker = authorClean.uppercase().take(4).ifEmpty { "POST" },
            postSnippet = resolvedSnippet,
            authorName = if (sq.anonymousMask) "Anonymous" else (knownProfPost?.authorName ?: authorClean),
            authorHandle = if (sq.anonymousMask) "anonymous" else authorClean,
            authorInitials = if (sq.anonymousMask) "AN" else authorClean.take(2).uppercase(),
            authorAvatarRes = if (sq.anonymousMask) null else knownProfPost?.avatarRes,
            authorAvatarUrl = if (sq.anonymousMask) null else (sq.authorAvatarUrl ?: knownProfPost?.avatarUrl),
            authorIsSquare = !sq.anonymousMask && resolvedTier.isOrg && (sq.authorIsSquare || knownProfPost?.isSquareAvatar == true),
            authorColorHex = if (sq.anonymousMask) 0xFF2E323B else (knownProfPost?.accentHex ?: sq.communityBg),
            authorTier = resolvedTier,
            affiliatedOrg = if (sq.anonymousMask) null else (sq.affiliatedOrg ?: knownProfPost?.affiliatedOrg),
            affiliatedOrgAvatarUrl = if (sq.anonymousMask) null else (sq.affiliatedOrgAvatarUrl ?: knownProfPost?.affiliatedOrgAvatarUrl),
            campus = sq.campus,
            sharesSupply = 0.0,
            heatScore = 0,
            ageHours = 0.0,
            priceFloorKz = 0.10,
            change24hPct = 0.0,
            volumeKz = 0.0,
            holders = 0,
            ownedShares = 0.0,
            avgEntryKz = 0.0,
            sparkline = emptyList(),
            views = 0,
            category = "campus",
            mediaRes = firstMedia?.resId,
            mediaUrl = firstMedia?.url,
            mediaItems = sq.effectiveMedia,
            thumbnailUrl = firstMedia?.thumbnailUrl,
            mediaCount = sq.effectiveMedia.size,
            isVideo = firstMedia?.isVideo == true,
            videoDurationLabel = firstMedia?.durationLabel.orEmpty(),
            postKind = "squad",
            traderChat = emptyList(),
        )
        marketAssets = listOf(newAsset) + marketAssets
        openMarketAssetId = newAsset.id
    }

    fun openMarketForReel(reel: ReelCardItem) {
        val aTier = when {
            reel.creatorIsGov -> SubscriptionTier.GOV_SCHOOL
            reel.creatorIsOrg -> SubscriptionTier.ORG_STARTER
            reel.creatorVerified -> SubscriptionTier.PREMIUM
            else -> SubscriptionTier.FREE
        }
        val existing = marketAssets.find { it.id == "pm-${reel.id}" }
        if (existing != null) {
            val refreshed = existing.copy(
                postSnippet = reel.caption,
                authorName = reel.creatorHandle,
                authorHandle = reel.creatorHandle,
                authorInitials = reel.creatorInitials,
                authorAvatarRes = reel.creatorAvatarRes ?: existing.authorAvatarRes,
                authorAvatarUrl = reel.creatorAvatarUrl ?: existing.authorAvatarUrl,
                authorIsSquare = aTier.isOrg && reel.creatorIsOrg,
                authorColorHex = reel.creatorColor,
                authorTier = aTier,
                affiliatedOrg = reel.affiliatedOrg,
                affiliatedOrgAvatarUrl = reel.affiliatedOrgAvatarUrl,
                mediaRes = reel.posterRes,
                mediaUrl = reel.videoUrl ?: reel.posterUrl,
                thumbnailUrl = reel.posterUrl,
                mediaCount = if (reel.posterRes != null || !reel.posterUrl.isNullOrBlank() || !reel.videoUrl.isNullOrBlank()) 1 else 0,
                isVideo = true,
                postKind = "reel",
            )
            marketAssets = marketAssets.map { if (it.id == existing.id) refreshed else it }
            openMarketAssetId = refreshed.id
            return
        }
        val newAsset = PostMarketAssetItem(
            id = "pm-${reel.id}",
            ticker = reel.creatorHandle.uppercase().take(4).ifEmpty { "REEL" },
            postSnippet = reel.caption,
            authorName = reel.creatorHandle,
            authorHandle = reel.creatorHandle,
            authorInitials = reel.creatorInitials,
            authorAvatarRes = reel.creatorAvatarRes,
            authorAvatarUrl = reel.creatorAvatarUrl,
            authorIsSquare = aTier.isOrg && reel.creatorIsOrg,
            authorColorHex = reel.creatorColor,
            authorTier = aTier,
            affiliatedOrg = reel.affiliatedOrg,
            affiliatedOrgAvatarUrl = reel.affiliatedOrgAvatarUrl,
            campus = reel.campus,
            sharesSupply = 0.0,
            heatScore = 0,
            ageHours = 0.0,
            priceFloorKz = 0.10,
            change24hPct = 0.0,
            volumeKz = 0.0,
            holders = 0,
            ownedShares = 0.0,
            avgEntryKz = 0.0,
            sparkline = emptyList(),
            views = 0,
            category = "trending",
            mediaRes = reel.posterRes,
            mediaUrl = reel.videoUrl ?: reel.posterUrl,
            thumbnailUrl = reel.posterUrl,
            mediaCount = if (reel.posterRes != null || !reel.posterUrl.isNullOrBlank() || !reel.videoUrl.isNullOrBlank()) 1 else 0,
            isVideo = true,
            videoDurationLabel = "",
            postKind = "reel",
            traderChat = emptyList(),
        )
        marketAssets = listOf(newAsset) + marketAssets
        openMarketAssetId = newAsset.id
    }

    fun handleCrosspostSquad(
        source: SquadThreadItem,
        targetCommunity: String,
        mono: String,
        bgHex: Long,
        avatarRes: Int?,
    ) {
        val targetSlug = if (targetCommunity.startsWith("k/", ignoreCase = true)) targetCommunity.lowercase() else "k/${targetCommunity.lowercase()}"
        val commIcon = communities.firstOrNull { it.slug.lowercase() == targetSlug || it.slug.equals(targetCommunity, ignoreCase = true) }?.avatarUrl
        val copy = SquadThreadItem(
            id = "sq-xp-${System.currentTimeMillis()}",
            community = targetCommunity,
            communityMono = mono,
            communityBg = bgHex,
            communityAvatarRes = avatarRes,
            communityAvatarUrl = commIcon,
            author = selfHandle.ifBlank { "you" },
            authorAvatarUrl = userAvatarUrl,
            authorIsSquare = isSquareAvatar,
            authorVerified = subscriptionTier != SubscriptionTier.FREE,
            authorIsGov = subscriptionTier.isGov,
            affiliatedOrg = userAffiliatedOrg,
            affiliatedOrgAvatarUrl = userAffiliatedOrgAvatarUrl,
            campus = campus,
            timeAgo = "now",
            flair = source.flair,
            anonymousMask = false,
            title = source.title,
            body = source.body,
            imageRes = source.imageRes,
            mediaItems = source.mediaItems,
            score = 1,
            userVote = 1,
            joined = true,
            commentCount = 0,
            comments = emptyList(),
            crosspostSourceId = source.id,
            crosspostOriginCommunity = source.community,
            crosspostOriginAuthor = source.author,
        )
        threads = listOf(copy) + threads.map { if (it.id == source.id) it.copy(crosspostedTo = targetCommunity) else it }
        showToast("Crossposted to $targetCommunity")
    }

    fun handleUncrosspostSquad(item: SquadThreadItem) {
        val sourceId = item.crosspostSourceId ?: item.id
        val removedCommunity = item.crosspostedTo ?: item.community
        val removedIds = threads.filter {
            it.crosspostSourceId == sourceId || (item.crosspostSourceId != null && it.id == item.id)
        }.map { it.id }.toSet()
        threads = threads.filterNot { it.id in removedIds }.map {
            if (it.id == sourceId) it.copy(crosspostedTo = null) else it
        }
        if (openSquadPostId in removedIds) openSquadPostId = null
        showToast("Removed crosspost from $removedCommunity")
    }

    // Native Android Back Navigation
    val anyShareSheetOpen = shareSheetPulseId != null || shareSheetSquadId != null || shareSheetReelId != null || shareSheetComment != null || crosspostPickerSquad != null
    BackHandler(
        enabled = browserUrl != null || openMediaPayload != null || showStoryComposer || openStoryIdx != null || showSearch || repostNoteReelId != null || anyShareSheetOpen || repostSheetPulse != null || repostSheetSquad != null || openMarketAssetId != null || showCampusPicker || (activeSpace != null && spaceExpanded) || activeSheet != null || showCompose || showAchievements || showProfile || isThreadOpen || drawerState.isOpen,
    ) {
        when {
            browserUrl != null -> browserUrl = null
            openMediaPayload != null -> openMediaPayload = null
            showStoryComposer -> { storySharedPostForComposer = null; showStoryComposer = false }
            openStoryIdx != null -> openStoryIdx = null
            showSearch -> showSearch = false
            repostNoteReelId != null -> repostNoteReelId = null
            crosspostPickerSquad != null -> crosspostPickerSquad = null
            shareSheetComment != null -> shareSheetComment = null
            shareSheetPulseId != null -> shareSheetPulseId = null
            shareSheetSquadId != null -> shareSheetSquadId = null
            shareSheetReelId != null -> shareSheetReelId = null
            repostSheetPulse != null -> repostSheetPulse = null
            repostSheetSquad != null -> repostSheetSquad = null
            openMarketAssetId != null -> openMarketAssetId = null
            showCampusPicker -> showCampusPicker = false
            activeSpace != null && spaceExpanded -> spaceExpanded = false
            activeSheet != null -> activeSheet = null
            showCompose -> { quotedPostForCompose = null; showCompose = false }
            showAchievements -> showAchievements = false
            showProfile -> { profileInitialEdit = false; showProfile = false }
            openPulsePostId != null -> openPulsePostId = null
            openSquadPostId != null -> openSquadPostId = null
            !openCommunityPageSlug.isNullOrBlank() -> openCommunityPageSlug = null
            drawerState.isOpen -> scope.launch { drawerState.close() }
        }
    }

    LaunchedEffect(pipHostState.activeVideo) {
        if (!isRobolectric && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val act = ctx as? ComponentActivity ?: return@LaunchedEffect
            com.kruz.app.media.buildKruzPipParams(act, pipHostState.activeVideo)?.let { params ->
                runCatching { act.setPictureInPictureParams(params) }
            }
        }
    }

    CompositionLocalProvider(
        LocalKruzPalette provides palette,
        LocalKruzLayoutInfo provides layoutInfo,
        LocalIndication provides KruzNoIndication,
        LocalUserAvatarBitmap provides userAvatarBitmap,
        LocalUserAvatarUrl provides userAvatarUrl,
        LocalUserIsSquareAvatar provides isSquareAvatar,
        LocalUserBannerBitmap provides userBannerCropped,
        LocalOpenMediaViewer provides { payload -> openMediaPayload = payload },
        LocalOpenInAppBrowser provides { url -> browserUrl = url },
        com.kruz.app.media.LocalKruzPipHost provides pipHostState,
    ) {
        ProvideTextStyle(value = TextStyle(fontFamily = KruzFontFamily)) {
            Box(modifier = Modifier.fillMaxSize()) {
            val curAuthStage = authStage
            if (curAuthStage != null) {
                OnboardingAuthScreen(
                    initialStage = curAuthStage,
                    initialCampus = campus,
                    oauthSeed = oauthOnboardingSeed,
                    onCancelOAuth = {
                        KruzSupabaseClient.signOut(ctx)
                        oauthOnboardingSeed = null
                        authStage = "welcome"
                    },
                    onCancelToApp = if (KruzSupabaseClient.isSignedIn && oauthOnboardingSeed == null) ({ authStage = null }) else null,
                    onComplete = { name, chosenHandle, chosenCampus, chosenAvatar, chosenUri, chosenAvatarUrl, isNew ->
                        oauthOnboardingSeed = null
                        resetAccountState()
                        userName = name.take(50)
                        if (chosenHandle.isNotBlank()) {
                            selfHandle = chosenHandle.lowercase().replace(Regex("[^a-z0-9_]"), "")
                            profileHandle = selfHandle
                        }
                        campus = chosenCampus
                        userAvatarRes = chosenAvatar
                        if (chosenUri != null) userAvatarUri = chosenUri
                        if (!chosenAvatarUrl.isNullOrBlank()) userAvatarUrl = chosenAvatarUrl
                        accountSwitchNonce += 1
                        // Reset all sub-screens/overlays so auth ALWAYS lands on clean main Home Pulse feed
                        openPulsePostId = null
                        openSquadPostId = null
                        openMarketAssetId = null
                        activeSheet = null
                        showProfile = false
                        profileInitialEdit = false
                        showCompose = false
                        quotedPostForCompose = null
                        showSearch = false
                        openStoryIdx = null
                        showStoryComposer = false
                        chatRoomOpen = false
                        repostSheetPulse = null
                        repostSheetSquad = null
                        shareSheetPulseId = null
                        shareSheetSquadId = null
                        shareSheetReelId = null
                        shareSheetComment = null
                        storySharedPostForComposer = null
                        crosspostPickerSquad = null
                        repostNoteReelId = null
                        activeTab = KruzTab.PULSE
                        if (isNew) {
                            showSplashOverlay = true
                            scope.launch {
                                runCatching {
                                    KruzSupabaseClient.fetchMyRankingSignals()?.let { sig ->
                                        if (sig.interests.isNotEmpty()) KruzSupabaseClient.seedOnboardingInterestSignals(sig.interests)
                                        rankingSignals = sig
                                        rankingEpoch += 1
                                    }
                                }
                            }
                        } else {
                            showToast("Welcome back, ${name.substringBefore(" ")}")
                        }
                        authStage = null
                    },
                )
            } else {
            val drawerGestureAllowed = !isExpanded && !isThreadOpen && !showProfile && !showAchievements && !showCompose && !showSearch &&
                !showStoryComposer && openStoryIdx == null && activeSheet == null &&
                openMarketAssetId == null && !showCampusPicker &&
                repostSheetPulse == null && repostSheetSquad == null && !anyShareSheetOpen &&
                !(activeSpace != null && spaceExpanded) && !showCallsHub && activeCall == null && incomingCall == null && openMediaPayload == null && browserUrl == null && !showCreateSpace && rootCommunityEditorMode == null && !showAppealSheet &&
                (activeTab == KruzTab.PULSE || activeTab == KruzTab.SQUADS || (activeTab == KruzTab.CHAT && !chatRoomOpen))
            LaunchedEffect(drawerGestureAllowed, drawerState.currentValue, drawerState.targetValue) {
                if (!drawerGestureAllowed && (drawerState.isOpen || drawerState.targetValue == DrawerValue.Open)) {
                    drawerState.close()
                }
            }
            val appMainContent: @Composable () -> Unit = {
                Box(modifier = Modifier.fillMaxSize().background(palette.bgCanvas)) {
                    val selfInitials = userName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "K" }
                    val deletePostEverywhere: (String) -> Unit = { postId ->
                        posts = removePulseOrThreadChild(posts, postId).map { p ->
                            if (p.quotedPost?.id == postId) {
                                p.copy(
                                    quotedPost = p.quotedPost.copy(
                                        isDeleted = true,
                                        deletedReason = "author",
                                        body = "",
                                        mediaItems = emptyList(),
                                        avatarUrl = null,
                                    ),
                                )
                            } else p
                        }
                        threads = threads.filterNot { it.id == postId }
                        reels = reels.filterNot { it.id == postId }
                        if (openPulsePostId == postId) openPulsePostId = null
                        if (openSquadPostId == postId) openSquadPostId = null
                        if (!isRobolectric && KruzSupabaseClient.isSignedIn && Regex("^[0-9a-fA-F-]{36}$").matches(postId)) {
                            scope.launch {
                                KruzSupabaseClient.deleteOwnPost(postId).onFailure { err ->
                                    showToast(err.message ?: "Could not delete post")
                                }
                            }
                        }
                        showToast("Post deleted")
                    }
                    val toggleLikePulse: (String) -> Unit = { id ->
                        val prevPost = findPulseOrThreadChild(posts, id)
                        val prevLiked = prevPost?.liked == true
                        val prevLikes = prevPost?.likes ?: 0
                        val nowLiked = !prevLiked
                        posts = updatePulseOrThreadChild(posts, id) { it.copy(liked = nowLiked, likes = (it.likes + if (nowLiked) 1 else -1).coerceAtLeast(0)) }
                        if (KruzSupabaseClient.isSignedIn) {
                            scope.launch {
                                val res = KruzSupabaseClient.togglePostEngagementDetailed(id, "like")
                                if (!res.ok) {
                                    if (res.code == "POST_DELETED" || res.code == "POST_NOT_FOUND") {
                                        posts = removePulseOrThreadChild(posts, id).map { p ->
                                            if (p.quotedPost?.id == id) p.copy(quotedPost = p.quotedPost.copy(isDeleted = true, deletedReason = res.deletedReason ?: "author", body = "", mediaItems = emptyList())) else p
                                        }
                                        showToast(res.message ?: "This post is no longer available.")
                                    } else {
                                        posts = updatePulseOrThreadChild(posts, id) { it.copy(liked = prevLiked, likes = prevLikes) }
                                    }
                                }
                            }
                        }
                    }
                    val toggleBookmarkPulse: (String) -> Unit = { id ->
                        val was = findPulseOrThreadChild(posts, id)?.bookmarked == true
                        val nowSaved = !was
                        posts = updatePulseOrThreadChild(posts, id) { it.copy(bookmarked = nowSaved) }
                        if (KruzSupabaseClient.isSignedIn) {
                            scope.launch {
                                val res = KruzSupabaseClient.togglePostEngagementDetailed(id, "bookmark")
                                if (!res.ok) {
                                    posts = updatePulseOrThreadChild(posts, id) { it.copy(bookmarked = was) }
                                    if (res.code == "POST_DELETED" || res.code == "POST_NOT_FOUND") {
                                        posts = removePulseOrThreadChild(posts, id)
                                        showToast(res.message ?: "This post is no longer available.")
                                    }
                                }
                            }
                        } else {
                            showToast(if (was) "Removed from Bookmarks" else "Added to Bookmarks")
                        }
                    }
                    val votePollPulse: (String, String) -> Unit = { postId, optionId ->
                        posts = posts.map { post ->
                            val poll = post.poll
                            if (post.id == postId && poll != null) {
                                val prevId = poll.userVotedId
                                if (prevId == optionId) {
                                    post.copy(
                                        poll = poll.copy(
                                            userVotedId = null,
                                            totalVotes = (poll.totalVotes - 1).coerceAtLeast(0),
                                            options = poll.options.map { opt ->
                                                if (opt.id == optionId) opt.copy(votes = (opt.votes - 1).coerceAtLeast(0)) else opt
                                            },
                                        ),
                                    )
                                } else {
                                    post.copy(
                                        poll = poll.copy(
                                            userVotedId = optionId,
                                            totalVotes = if (prevId == null) poll.totalVotes + 1 else poll.totalVotes,
                                            options = poll.options.map { opt ->
                                                when (opt.id) {
                                                    optionId -> opt.copy(votes = opt.votes + 1)
                                                    prevId -> opt.copy(votes = (opt.votes - 1).coerceAtLeast(0))
                                                    else -> opt
                                                }
                                            },
                                        ),
                                    )
                                }
                            } else post
                        }
                        if (KruzSupabaseClient.isSignedIn) {
                            scope.launch { KruzSupabaseClient.togglePollVote(postId, optionId) }
                        }
                    }
                    val voteSeqByPost = remember { mutableMapOf<String, Int>() }
                    val voteSquad: (String, Int) -> Unit = { id, dir ->
                        val current = threads.find { it.id == id }
                        val prevVote = current?.userVote ?: 0
                        val updated = com.kruz.app.ui.screens.applySilentSquadVote(
                            upvotes = current?.score ?: 0,
                            downvotes = current?.downvotes ?: 0,
                            currentVote = prevVote,
                            direction = dir,
                        )
                        val seq = (voteSeqByPost[id] ?: 0) + 1
                        voteSeqByPost[id] = seq
                        threads = threads.map {
                            if (it.id == id) {
                                it.copy(userVote = updated.vote, score = updated.upvotes, downvotes = updated.downvotes)
                            } else it
                        }
                        if (KruzSupabaseClient.isSignedIn) {
                            scope.launch {
                                KruzSupabaseClient.setSquadVoteRpc(id, updated.vote).onSuccess { res ->
                                    if (voteSeqByPost[id] == seq) {
                                        val authVote = res.optInt("vote", updated.vote)
                                        val authUp = res.optInt("upvotes_count", updated.upvotes)
                                        val authDown = res.optInt("downvotes_count", updated.downvotes)
                                        threads = threads.map {
                                            if (it.id == id) it.copy(userVote = authVote, score = authUp, downvotes = authDown) else it
                                        }
                                    }
                                }
                            }
                        }
                    }
                    val toggleJoinCommunityBySlug: (String) -> Unit = { rawSlug ->
                        val norm = if (rawSlug.startsWith("k/", ignoreCase = true)) rawSlug else "k/$rawSlug"
                        val normKey = norm.lowercase()
                        val target = communities.find { it.slug.equals(norm, ignoreCase = true) }
                        val prevJoined = target?.joined ?: threads.any { it.community.equals(norm, ignoreCase = true) && it.joined }
                        val prevCount = target?.membersCount ?: 0
                        val nextJoined = !prevJoined
                        communities = communities.map { c ->
                            if (!c.slug.equals(norm, ignoreCase = true)) c
                            else c.copy(joined = nextJoined, membersCount = (c.membersCount + if (nextJoined) 1 else -1).coerceAtLeast(0))
                        }
                        threads = threads.map { t ->
                            if (t.community.lowercase() == normKey) t.copy(joined = nextJoined) else t
                        }
                        if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                            scope.launch {
                                val res = if (nextJoined) KruzSupabaseClient.joinCommunity(norm) else KruzSupabaseClient.leaveCommunity(norm)
                                if (res.isFailure) {
                                    communities = communities.map { c ->
                                        if (!c.slug.equals(norm, ignoreCase = true)) c
                                        else c.copy(joined = prevJoined, membersCount = prevCount)
                                    }
                                    threads = threads.map { t ->
                                        if (t.community.lowercase() == normKey) t.copy(joined = prevJoined) else t
                                    }
                                    showToast("Could not update membership")
                                } else {
                                    val serverCount = res.getOrNull()?.optInt("members_count", -1) ?: -1
                                    if (serverCount >= 0) {
                                        communities = communities.map { c ->
                                            if (c.slug.equals(norm, ignoreCase = true)) c.copy(membersCount = serverCount, joined = nextJoined) else c
                                        }
                                    }
                                }
                            }
                        }
                        showToast(if (nextJoined) "Joined $norm" else "Left $norm")
                    }
                    val toggleJoinSquad: (String) -> Unit = { id ->
                        val comm = threads.find { it.id == id }?.community
                        if (!comm.isNullOrBlank()) toggleJoinCommunityBySlug(comm)
                    }
                    val updateSpaceAcrossState: (String, (SpaceItem) -> SpaceItem) -> Unit = { sid, fn ->
                        spaces = spaces.map { if (it.id == sid) fn(it) else it }
                        posts = posts.map { p -> if (p.space?.id == sid) p.copy(space = fn(p.space)) else p }
                        activeSpace?.takeIf { it.id == sid }?.let { activeSpace = fn(it) }
                    }
                    val handleJoinSpace: (SpaceItem) -> Unit = { sp ->
                        activeSpace = sp
                        spaceExpanded = true
                        if (!isRobolectric && KruzSupabaseClient.isSignedIn && sp.id.length == 36) {
                            scope.launch {
                                KruzSupabaseClient.joinSpace(sp.id).onSuccess { res ->
                                    val cnt = res.optInt("listeners_count", sp.listeners)
                                    val pk = res.optInt("peak_listeners", maxOf(sp.peakListeners, cnt))
                                    updateSpaceAcrossState(sp.id) { it.copy(listeners = cnt, peakListeners = pk) }
                                }
                            }
                        }
                    }
                    val handleStartScheduledSpace: (SpaceItem) -> Unit = { sp ->
                        updateSpaceAcrossState(sp.id) { it.copy(status = "live", listeners = maxOf(1, it.listeners)) }
                        activeSpace = sp.copy(status = "live", listeners = maxOf(1, sp.listeners))
                        spaceExpanded = true
                        if (!isRobolectric && KruzSupabaseClient.isSignedIn && sp.id.length == 36) {
                            scope.launch {
                                KruzSupabaseClient.startScheduledSpace(sp.id).onFailure { err ->
                                    showToast(com.kruz.app.util.KruzErrorFormatter.friendly(err, "Could not start Space. Please try again."))
                                }
                            }
                        }
                        showToast("Space is now live")
                    }
                    val handleEndSpace: (SpaceItem) -> Unit = { sp ->
                        spaceEndFallbackJob?.cancel()
                        spaceEndFallbackJob = null
                        spaceIsSavingReplay = false
                        spaceIsRecording = false
                        spaceRtcConnected = false
                        spaceRtcSpeakingIds = emptySet()
                        com.kruz.app.media.KruzMediaSessionBridge.clear(ctx, mediaId = "space:${sp.id}")
                        com.kruz.app.push.KruzLiveCapsuleHelper.stopLiveSpace(ctx, sp.id)
                        updateSpaceAcrossState(sp.id) { it.copy(status = "ended", listeners = 0) }
                        if (activeSpace?.id == sp.id) {
                            activeSpace = null
                            spaceExpanded = false
                        }
                        if (!isRobolectric && KruzSupabaseClient.isSignedIn && sp.id.length == 36) {
                            scope.launch {
                                KruzSupabaseClient.endSpace(sp.id).onFailure { err ->
                                    showToast(com.kruz.app.util.KruzErrorFormatter.friendly(err, "Could not end Space. Please try again."))
                                }
                            }
                        }
                        showToast("Space ended")
                    }
                    val triggerEndActiveSpace: () -> Unit = {
                        val sp = activeSpace
                        if (sp != null) {
                            val isHostNow = sp.hostId.isNotBlank() && sp.hostId == KruzSupabaseClient.currentUserId
                            val isUuid = sp.id.length == 36
                            if (isHostNow && sp.recordSpace && isUuid && !isRobolectric) {
                                if (!spaceIsSavingReplay) {
                                    spaceIsSavingReplay = true
                                    spaceEndRecordingNonce += 1
                                    showToast("Saving Space replay...")
                                    spaceEndFallbackJob?.cancel()
                                    spaceEndFallbackJob = scope.launch {
                                        kotlinx.coroutines.delay(25_000L)
                                        if (spaceIsSavingReplay && activeSpace?.id == sp.id) {
                                            showToast("Space ended · Could not finish saving replay")
                                            handleEndSpace(sp)
                                        }
                                    }
                                }
                            } else {
                                handleEndSpace(sp)
                            }
                        }
                    }
                    val handleLeaveSpace: () -> Unit = {
                        val cur = activeSpace
                        spaceEndFallbackJob?.cancel()
                        spaceEndFallbackJob = null
                        spaceIsSavingReplay = false
                        spaceIsRecording = false
                        spaceRtcConnected = false
                        spaceRtcSpeakingIds = emptySet()
                        if (cur != null) {
                            com.kruz.app.media.KruzMediaSessionBridge.clear(ctx, mediaId = "space:${cur.id}")
                            com.kruz.app.push.KruzLiveCapsuleHelper.stopLiveSpace(ctx, cur.id)
                        }
                        activeSpace = null
                        spaceExpanded = false
                        if (cur != null && !isRobolectric && KruzSupabaseClient.isSignedIn && cur.id.length == 36) {
                            scope.launch {
                                KruzSupabaseClient.leaveSpace(cur.id).onSuccess { res ->
                                    val cnt = res.optInt("listeners_count", -1)
                                    if (cnt >= 0) updateSpaceAcrossState(cur.id) { it.copy(listeners = cnt) }
                                }
                            }
                        }
                    }
                    LaunchedEffect(Unit) {
                        com.kruz.app.push.KruzSpaceCapsuleBus.events.collect { ev ->
                            when (ev) {
                                is com.kruz.app.push.KruzSpaceCapsuleEvent.ToggleMute -> {
                                    val cur = activeSpace
                                    if (cur != null && cur.id == ev.spaceId && spaceRoleIsStage) {
                                        val isHiddenFromMini = spaceExpanded.not() && (isFullBleed || isThreadOpen || isChatRoomOpen)
                                        if (isHiddenFromMini) {
                                            val next = !spaceSelfMuted
                                            spaceSelfMuted = next
                                            com.kruz.app.push.KruzLiveCapsuleHelper.startOrUpdateLiveSpace(
                                                context = ctx,
                                                spaceId = cur.id,
                                                title = cur.title.ifBlank { "Live Space" },
                                                hostName = cur.hostName.ifBlank { "Host" },
                                                listenersCount = cur.listeners,
                                                isPlaying = true,
                                                isReplay = false,
                                                isMuted = next,
                                                canSpeak = true,
                                                speakerLabel = if (cur.hostId == KruzSupabaseClient.currentUserId) "Hosting" else "On stage",
                                            )
                                            if (!isRobolectric && KruzSupabaseClient.isSignedIn && ev.spaceId.length == 36) {
                                                scope.launch {
                                                    KruzSupabaseClient.setSpaceMute(ev.spaceId, next)
                                                }
                                            }
                                        }
                                    }
                                }
                                is com.kruz.app.push.KruzSpaceCapsuleEvent.TogglePlayPause -> {
                                    com.kruz.app.media.KruzSpaceReplayEngine.togglePlayPause(ctx)
                                }
                                is com.kruz.app.push.KruzSpaceCapsuleEvent.LeaveSpace -> {
                                    if (activeSpace?.id == ev.spaceId) {
                                        handleLeaveSpace()
                                    } else if (com.kruz.app.media.KruzSpaceReplayEngine.activeSpace?.id == ev.spaceId) {
                                        com.kruz.app.media.KruzSpaceReplayEngine.stop(ctx)
                                    }
                                }
                            }
                        }
                    }
                    val handleToggleSpaceReminder: (SpaceItem) -> Unit = { sp ->
                        val nextRem = !sp.reminded
                        updateSpaceAcrossState(sp.id) {
                            it.copy(reminded = nextRem, remindersCount = (it.remindersCount + if (nextRem) 1 else -1).coerceAtLeast(0))
                        }
                        if (!isRobolectric && KruzSupabaseClient.isSignedIn && sp.id.length == 36) {
                            scope.launch {
                                KruzSupabaseClient.toggleSpaceReminder(sp.id).onSuccess { res ->
                                    val r = res.optBoolean("reminded", nextRem)
                                    val c = res.optInt("reminders_count", sp.remindersCount)
                                    updateSpaceAcrossState(sp.id) { it.copy(reminded = r, remindersCount = c) }
                                }
                            }
                        }
                        showToast(if (nextRem) "Reminder set for Space" else "Reminder removed")
                    }
                    val handleCreateSpace: (String, String, String?, Boolean, String?) -> Unit = { title, topic, schedIso, rec, bodyText ->
                        showCreateSpace = false
                        if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                            scope.launch {
                                KruzSupabaseClient.createSpace(title, topic, campus, schedIso, rec, bodyText)
                                    .onSuccess { res ->
                                        val isLiveNow = schedIso.isNullOrBlank()
                                        val spInit = userName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "H" }
                                        val spObj = SpaceItem(
                                            id = res.optString("id"),
                                            title = title,
                                            campus = campus,
                                            topic = topic,
                                            listeners = if (isLiveNow) 1 else 0,
                                            avatarOneRes = userAvatarRes,
                                            avatarOneInitials = spInit,
                                            avatarOneColor = if (subscriptionTier.isOrg) 0xFF1F2430L else 0xFF2E323BL,
                                            hostId = KruzSupabaseClient.currentUserId.orEmpty(),
                                            hostName = userName.ifBlank { "Host" },
                                            hostHandle = selfHandle,
                                            hostAvatarUrl = userAvatarUrl,
                                            hostIsSquare = isSquareAvatar,
                                            hostVerified = subscriptionTier != SubscriptionTier.FREE,
                                            hostIsGov = subscriptionTier.isGov,
                                            hostAffiliatedOrg = userAffiliatedOrg,
                                            hostAffiliatedOrgAvatarUrl = userAffiliatedOrgAvatarUrl,
                                            status = if (isLiveNow) "live" else "scheduled",
                                            scheduledForIso = schedIso,
                                            recordSpace = rec,
                                            peakListeners = if (isLiveNow) 1 else 0,
                                            postId = KruzSupabaseClient.optClean(res, "post_id"),
                                            speakers = listOf(SpaceSpeakerItem(userName.ifBlank { "Host" }, "Host", spInit, 0xFF2E323BL, avatarUrl = userAvatarUrl, isSquare = isSquareAvatar, speaking = isLiveNow)),
                                        )
                                        spaces = listOf(spObj) + spaces.filterNot { it.id == spObj.id }
                                        val pid = spObj.postId
                                        if (!pid.isNullOrBlank()) {
                                            posts = listOf(
                                                PulsePostItem(
                                                    id = pid,
                                                    authorName = userName.ifBlank { "You" },
                                                    handle = selfHandle.ifBlank { "you" },
                                                    campus = campus,
                                                    initials = spInit,
                                                    accentHex = 0xFF2E323B,
                                                    avatarRes = userAvatarRes,
                                                    avatarUrl = userAvatarUrl,
                                                    isSquareAvatar = isSquareAvatar,
                                                    verified = subscriptionTier != SubscriptionTier.FREE,
                                                    isGov = subscriptionTier.isGov,
                                                    affiliatedOrg = userAffiliatedOrg,
                                                    affiliatedOrgAvatarUrl = userAffiliatedOrgAvatarUrl,
                                                    timeAgo = "now",
                                                    timestampFull = "Just now",
                                                    category = "for-you",
                                                    body = bodyText?.takeIf { it.isNotBlank() } ?: if (isLiveNow) "Live now on Kruz Spaces: $title" else "Scheduled a Kruz Space: $title",
                                                    space = spObj,
                                                    views = 1,
                                                    likes = 0,
                                                    reposts = 0,
                                                ),
                                            ) + posts
                                        }
                                        if (isLiveNow) {
                                            activeSpace = spObj
                                            spaceExpanded = true
                                        }
                                        showToast(if (isLiveNow) "You're live!" else "Space scheduled")
                                    }
                                    .onFailure { err -> showToast(com.kruz.app.util.KruzErrorFormatter.friendly(err, "Could not create Space. Please try again.")) }
                            }
                        } else {
                            showToast("Sign in to host a Space")
                        }
                    }
                    val toggleBookmarkSquad: (String) -> Unit = { id ->
                        val nowSaved = threads.find { it.id == id }?.bookmarked != true
                        threads = threads.map { if (it.id == id) it.copy(bookmarked = nowSaved) else it }
                        if (KruzSupabaseClient.isSignedIn) {
                            scope.launch { KruzSupabaseClient.togglePostEngagement(id, "bookmark", nowSaved) }
                        }
                        showToast(if (nowSaved) "Added to Bookmarks" else "Removed from Bookmarks")
                    }

                    val marketVolumesByPostId = remember(marketAssets) {
                        marketAssets.associate { it.id.removePrefix("pm-") to it.volumeKz }
                    }

                    val renderPulseFeed: @Composable (androidx.compose.ui.unit.Dp, androidx.compose.ui.unit.Dp) -> Unit = { topPad, bottomPad ->
                        PulseFeedScreen(
                            campus = campus,
                            posts = posts,
                            isLoading = isHydratingFeed,
                            stories = stories,
                            selfStory = selfStory,
                            spaces = spaces,
                            currentUserHandle = selfHandle,
                            openPostId = openPulsePostId,
                            initialFocusedReplyId = openPulseCommentId,
                            focusCommentNonce = commentFocusNonce,
                            expandSpacesNonce = expandSpacesNonce,
                            repostedComments = feedRepostedComments,
                            rankingSignals = rankingSignals,
                            rankingEpoch = rankingEpoch,
                            liveViewCounts = liveViewCounts,
                            marketVolumesByPostId = marketVolumesByPostId,
                            onRefreshFeed = {
                                scope.launch {
                                    runCatching { KruzSupabaseClient.fetchMyRankingSignals() }.getOrNull()?.let { sig ->
                                        rankingSignals = sig
                                    }
                                    rankingEpoch += 1
                                }
                            },
                            onOpenRepostedComment = { rc ->
                                openContentTarget(rc.parentPostId, rc.id, rc.parentPostKind, rc.parentCommunitySlug)
                            },
                            userAvatarRes = userAvatarRes,
                            userAvatarUrl = userAvatarUrl,
                            userInitials = selfInitials,
                            onOpenPost = { nextId ->
                                openPulseCommentId = null
                                openPulsePostId = nextId
                                if (!nextId.isNullOrBlank() && !isRobolectric && KruzSupabaseClient.isSignedIn) {
                                    scope.launch { KruzSupabaseClient.recordPostAnalyticsEvent(nextId, "detail_expand") }
                                }
                            },
                            onOpenPostAnalytics = { postId -> activePostAnalyticsId = postId },
                            onOpenQuotedPost = openQuotedPostTarget,
                            onOpenStory = { idx -> openStoryIdx = idx },
                            onOpenStoryComposer = { showStoryComposer = true },
                            onJoinSpace = handleJoinSpace,
                            onOpenCreateSpace = { showCreateSpace = true },
                            onStartScheduledSpace = handleStartScheduledSpace,
                            onToggleSpaceReminder = handleToggleSpaceReminder,
                            currentUserId = KruzSupabaseClient.currentUserId,
                            onOpenProfile = { handle ->
                                profileHandle = handle
                                profileInitialTab = 0
                                profileInitialEdit = false
                                profileInitialConnectionsTab = null
                                showProfile = true
                            },
                            onSearchHashtag = { tag ->
                                searchInitialQuery = tag
                                searchInitialTab = 0
                                showSearch = true
                            },
                            onOpenPostMarket = ::openMarketForPulsePost,
                            onOpenRepostMenu = { post -> repostSheetPulse = post },
                            onQuotePost = { post ->
                                quotedPostForCompose = post
                                composeInitialMode = "Post"
                                showCompose = true
                            },
                            onEditPost = { post ->
                                editTarget = com.kruz.app.ui.components.KruzEditTarget(
                                    kind = "pulse",
                                    id = post.id,
                                    body = post.body,
                                    mediaItems = post.mediaItems,
                                    linkPreview = post.linkPreview,
                                    editCount = post.editCount,
                                )
                            },
                            onDeletePost = deletePostEverywhere,
                            pinnedPostId = pinnedPostId,
                            onTogglePinPost = { id ->
                                val nextPin = if (pinnedPostId == id) null else id
                                pinnedPostId = nextPin
                                if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                    scope.launch { KruzSupabaseClient.setPinnedPost(nextPin) }
                                }
                            },
                            onSharePost = { post -> shareSheetPulseId = post.id },
                            onOpenShareSheet = { post -> shareSheetPulseId = post.id },
                            onToggleLike = { id ->
                                val nowLiked = findPulseOrThreadChild(posts, id)?.liked != true
                                posts = updatePulseOrThreadChild(posts, id) { it.copy(liked = nowLiked, likes = (it.likes + if (nowLiked) 1 else -1).coerceAtLeast(0)) }
                                if (KruzSupabaseClient.isSignedIn) {
                                    scope.launch { KruzSupabaseClient.togglePostEngagement(id, "like", nowLiked) }
                                }
                            },
                            onToggleRepost = { id ->
                                val nowReposted = findPulseOrThreadChild(posts, id)?.reposted != true
                                posts = updatePulseOrThreadChild(posts, id) { it.copy(reposted = nowReposted, reposts = (it.reposts + if (nowReposted) 1 else -1).coerceAtLeast(0)) }
                                if (KruzSupabaseClient.isSignedIn) {
                                    scope.launch { KruzSupabaseClient.togglePostEngagement(id, "repost", nowReposted) }
                                }
                            },
                            onToggleBookmark = { id ->
                                val was = findPulseOrThreadChild(posts, id)?.bookmarked == true
                                val nowSaved = !was
                                posts = updatePulseOrThreadChild(posts, id) { it.copy(bookmarked = nowSaved) }
                                if (KruzSupabaseClient.isSignedIn) {
                                    scope.launch { KruzSupabaseClient.togglePostEngagement(id, "bookmark", nowSaved) }
                                }
                                showToast(if (was) "Removed from Bookmarks" else "Added to Bookmarks")
                            },
                            onOpenCommunity = { slug ->
                                openPulsePostId = null
                                val norm = if (slug.startsWith("k/", ignoreCase = true)) slug else "k/$slug"
                                selectedSquadCommunity = norm
                                openCommunityPageSlug = norm
                                activeTab = KruzTab.SQUADS
                            },
                            onToggleReplyLike = { postId, replyId ->
                                posts = posts.map { p ->
                                    if (p.id == postId) p.copy(replies = updateReplyTree(p.replies, replyId) { r ->
                                        r.copy(liked = !r.liked, likes = (r.likes + if (r.liked) -1 else 1).coerceAtLeast(0))
                                    }) else p
                                }
                                if (KruzSupabaseClient.isSignedIn && replyId.length == 36) {
                                    scope.launch { KruzSupabaseClient.toggleCommentEngagement(replyId, "like") }
                                }
                            },
                            onToggleReplyRepost = { postId, replyId ->
                                posts = posts.map { p ->
                                    if (p.id == postId) p.copy(replies = updateReplyTree(p.replies, replyId) { r ->
                                        r.copy(reposted = !r.reposted, reposts = (r.reposts + if (r.reposted) -1 else 1).coerceAtLeast(0))
                                    }) else p
                                }
                                if (KruzSupabaseClient.isSignedIn && replyId.length == 36) {
                                    scope.launch {
                                        KruzSupabaseClient.toggleCommentEngagement(replyId, "repost")
                                        val rcArr = runCatching { KruzSupabaseClient.listFeedRepostedComments(20) }.getOrNull()
                                        if (rcArr != null) feedRepostedComments = parseRepostedCommentItems(rcArr)
                                    }
                                }
                            },
                            onToggleReplyBookmark = { postId, replyId ->
                                var nowSaved = false
                                posts = posts.map { p ->
                                    if (p.id == postId) p.copy(replies = updateReplyTree(p.replies, replyId) { r ->
                                        nowSaved = !r.bookmarked
                                        r.copy(bookmarked = nowSaved, bookmarks = (r.bookmarks + if (nowSaved) 1 else -1).coerceAtLeast(0))
                                    }) else p
                                }
                                if (KruzSupabaseClient.isSignedIn && replyId.length == 36) {
                                    scope.launch {
                                        KruzSupabaseClient.toggleCommentEngagement(replyId, "bookmark")
                                        val bcArr = KruzSupabaseClient.listBookmarkedComments(60)
                                        bookmarkedComments = buildList {
                                            for (bi in 0 until bcArr.length()) {
                                                val b = bcArr.optJSONObject(bi) ?: continue
                                                val bTier = parseTier(KruzSupabaseClient.optClean(b, "account_tier"))
                                                add(
                                                    BookmarkedCommentItem(
                                                        id = b.optString("id"),
                                                        postId = b.optString("post_id"),
                                                        postKind = KruzSupabaseClient.optClean(b, "post_kind") ?: "pulse",
                                                        postBody = KruzSupabaseClient.optClean(b, "post_body") ?: "",
                                                        postAuthorHandle = KruzSupabaseClient.optClean(b, "post_author_handle") ?: "",
                                                        authorName = KruzSupabaseClient.optClean(b, "display_name") ?: KruzSupabaseClient.optClean(b, "handle") ?: "Kruz User",
                                                        handle = KruzSupabaseClient.optClean(b, "handle") ?: "",
                                                        avatarUrl = KruzSupabaseClient.optClean(b, "avatar_url"),
                                                        isSquareAvatar = bTier.isOrg && KruzSupabaseClient.optClean(b, "avatar_shape") == "square",
                                                        verified = bTier != SubscriptionTier.FREE,
                                                        isOrg = bTier.isOrg,
                                                        isGov = bTier.isGov,
                                                        affiliatedOrg = KruzSupabaseClient.optClean(b, "affiliated_org"),
                                                        affiliatedOrgAvatarUrl = KruzSupabaseClient.optClean(b, "affiliated_org_avatar_url"),
                                                        body = KruzSupabaseClient.optClean(b, "body") ?: "",
                                                        likes = b.optInt("likes_count", 0),
                                                        reposts = b.optInt("reposts_count", 0),
                                                        quotes = b.optInt("quotes_count", 0),
                                                        viewerLiked = b.optBoolean("viewer_liked", false),
                                                        viewerReposted = b.optBoolean("viewer_reposted", false),
                                                        timeAgo = fmtRelativeTime(KruzSupabaseClient.optClean(b, "created_at")),
                                                    ),
                                                )
                                            }
                                        }
                                    }
                                }
                                showToast(if (nowSaved) "Comment bookmarked" else "Removed from Bookmarks")
                            },
                            onQuoteReply = { parentPost, reply ->
                                val snap = QuotedPostSnapshot(
                                    id = reply.id,
                                    authorName = reply.authorName,
                                    handle = reply.handle,
                                    campus = parentPost.campus,
                                    initials = reply.initials,
                                    accentHex = reply.accentHex,
                                    avatarRes = reply.avatarRes,
                                    avatarUrl = reply.avatarUrl,
                                    isSquareAvatar = reply.isSquareAvatar,
                                    verified = reply.verified,
                                    isGov = reply.isGov,
                                    affiliatedOrg = reply.affiliatedOrg,
                                    affiliatedOrgAvatarUrl = reply.affiliatedOrgAvatarUrl,
                                    timeAgo = reply.timeAgo,
                                    body = reply.body,
                                    mediaItems = reply.mediaItems,
                                    isComment = true,
                                    parentPostId = parentPost.id,
                                    parentPostKind = "pulse",
                                )
                                quotedPostForCompose = PulsePostItem(
                                    id = reply.id,
                                    authorName = reply.authorName,
                                    handle = reply.handle,
                                    campus = parentPost.campus,
                                    initials = reply.initials,
                                    accentHex = reply.accentHex,
                                    avatarRes = reply.avatarRes,
                                    avatarUrl = reply.avatarUrl,
                                    isSquareAvatar = reply.isSquareAvatar,
                                    verified = reply.verified,
                                    isGov = reply.isGov,
                                    affiliatedOrg = reply.affiliatedOrg,
                                    affiliatedOrgAvatarUrl = reply.affiliatedOrgAvatarUrl,
                                    timeAgo = reply.timeAgo,
                                    timestampFull = parentPost.id,
                                    category = "quoted-comment",
                                    body = reply.body,
                                    mediaItems = reply.mediaItems,
                                    quotedPost = snap,
                                    views = 0,
                                    likes = reply.likes,
                                    reposts = reply.reposts,
                                )
                                composeInitialMode = "Post"
                                showCompose = true
                            },
                            onShareReply = { parentPost, reply ->
                                shareSheetComment = com.kruz.app.media.SharedCommentPayload(
                                    parentPostId = parentPost.id,
                                    parentPostKind = "pulse",
                                    commentId = reply.id,
                                    authorName = reply.authorName,
                                    authorHandle = reply.handle,
                                    authorAvatarUrl = reply.avatarUrl,
                                    authorIsSquare = reply.isSquareAvatar,
                                    authorVerified = reply.verified,
                                    authorIsGov = reply.isGov,
                                    authorAffiliatedOrg = reply.affiliatedOrg,
                                    authorAffiliatedOrgAvatarUrl = reply.affiliatedOrgAvatarUrl,
                                    body = reply.body,
                                )
                            },
                            onVotePoll = { postId, optionId ->
                                posts = posts.map { post ->
                                    val poll = post.poll
                                    if (post.id == postId && poll != null) {
                                        val prevId = poll.userVotedId
                                        if (prevId == optionId) {
                                            post.copy(
                                                poll = poll.copy(
                                                    userVotedId = null,
                                                    totalVotes = (poll.totalVotes - 1).coerceAtLeast(0),
                                                    options = poll.options.map { opt ->
                                                        if (opt.id == optionId) opt.copy(votes = (opt.votes - 1).coerceAtLeast(0)) else opt
                                                    },
                                                ),
                                            )
                                        } else {
                                            post.copy(
                                                poll = poll.copy(
                                                    userVotedId = optionId,
                                                    totalVotes = if (prevId == null) poll.totalVotes + 1 else poll.totalVotes,
                                                    options = poll.options.map { opt ->
                                                        when (opt.id) {
                                                            optionId -> opt.copy(votes = opt.votes + 1)
                                                            prevId -> opt.copy(votes = (opt.votes - 1).coerceAtLeast(0))
                                                            else -> opt
                                                        }
                                                    },
                                                ),
                                            )
                                        }
                                    } else post
                                }
                                if (KruzSupabaseClient.isSignedIn) {
                                    scope.launch { KruzSupabaseClient.togglePollVote(postId, optionId) }
                                }
                            },
                            onAddReply = { postId, body, parentReplyId, imageUrl, linkPreview, anonymousMask ->
                                val tempId = "r-${System.currentTimeMillis()}"
                                val entry = PulseReplyItem(
                                    id = tempId,
                                    authorId = KruzSupabaseClient.currentUserId.orEmpty(),
                                    authorName = if (anonymousMask) "Anonymous" else userName.ifBlank { "You" },
                                    handle = if (anonymousMask) "anonymous" else selfHandle.ifBlank { "you" },
                                    initials = if (anonymousMask) "?" else userName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).ifBlank { "K" },
                                    accentHex = if (anonymousMask) 0xFF2C2C32 else 0xFF2E323B,
                                    avatarRes = if (anonymousMask) null else userAvatarRes,
                                    avatarUrl = if (anonymousMask) null else userAvatarUrl,
                                    isSquareAvatar = !anonymousMask && isSquareAvatar,
                                    verified = !anonymousMask && subscriptionTier != SubscriptionTier.FREE,
                                    affiliatedOrg = if (anonymousMask) null else userAffiliatedOrg,
                                    affiliatedOrgAvatarUrl = if (anonymousMask) null else userAffiliatedOrgAvatarUrl,
                                    timeAgo = "now",
                                    body = body,
                                    linkPreview = linkPreview,
                                    likes = 0,
                                    mediaItems = imageUrl?.let { listOf(PostMediaItem(url = it)) } ?: emptyList(),
                                    anonymousMask = anonymousMask,
                                )
                                posts = updatePulseOrThreadChild(posts, postId) {
                                    it.copy(
                                        replies = if (parentReplyId != null) {
                                            appendReplyTree(it.replies, parentReplyId, entry)
                                        } else {
                                            it.replies + entry
                                        },
                                    )
                                }
                                if (KruzSupabaseClient.isSignedIn) {
                                    val resolvedParentId = parentReplyId?.let { tempToRealCommentIds[it] ?: it }
                                    scope.launch {
                                        val finalMediaUrl = if (!imageUrl.isNullOrBlank() && (imageUrl.startsWith("content://") || imageUrl.startsWith("file://"))) {
                                            KruzSupabaseClient.uploadMediaUri(
                                                context = ctx,
                                                folder = "comments",
                                                uriString = imageUrl,
                                                isVideo = false,
                                                uploadLabel = "Uploading reply photo...",
                                            ) ?: imageUrl
                                        } else {
                                            imageUrl
                                        }
                                        val inserted = KruzSupabaseClient.insertComment(
                                            postId = postId,
                                            body = body,
                                            parentId = resolvedParentId,
                                            anonymousMask = anonymousMask,
                                            mediaUrl = finalMediaUrl,
                                            linkPreviewJson = linkPreview?.toJsonObject(),
                                        )
                                        val realId = inserted?.optString("id")?.takeIf { it.isNotBlank() }
                                        if (realId != null) {
                                            tempToRealCommentIds[tempId] = realId
                                            posts = updatePulseOrThreadChild(posts, postId) { p ->
                                                p.copy(replies = updateReplyTree(p.replies, tempId) {
                                                    it.copy(
                                                        id = realId,
                                                        mediaItems = if (!finalMediaUrl.isNullOrBlank()) listOf(PostMediaItem(url = finalMediaUrl)) else it.mediaItems,
                                                    )
                                                })
                                            }
                                        }
                                    }
                                }
                                showToast("Reply posted")
                            },
                            onDeleteReply = { postId, replyId, body ->
                                val prevPosts = posts
                                posts = updatePulseOrThreadChild(posts, postId) { p ->
                                    val (nextReplies, _) = removePulseReplyTree(p.replies, replyId)
                                    p.copy(replies = nextReplies)
                                }
                                if (KruzSupabaseClient.isSignedIn) {
                                    val resolvedId = tempToRealCommentIds[replyId] ?: replyId
                                    scope.launch {
                                        val res = KruzSupabaseClient.deleteOwnCommentAny(
                                            commentId = resolvedId,
                                            postId = postId,
                                            body = body,
                                        )
                                        if (!KruzSupabaseClient.isCommentDeleteConfirmed(res)) {
                                            posts = prevPosts
                                            showToast("Could not delete reply")
                                        }
                                    }
                                }
                            },
                            onAppendToThread = { rootPostId, lastPostId, nextPosition, body ->
                                val clean = body.trim()
                                if (clean.isNotBlank()) {
                                    val selfInit = userName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).ifBlank { "K" }
                                    val tempChildId = "p-thr-${System.currentTimeMillis()}"
                                    val rootPost = findThreadRootForPost(posts, rootPostId)
                                    val newChild = PulsePostItem(
                                        id = tempChildId,
                                        authorName = userName.ifBlank { "You" },
                                        handle = selfHandle.ifBlank { "you" },
                                        campus = rootPost?.campus ?: campus,
                                        initials = selfInit,
                                        accentHex = 0xFF2E323B,
                                        avatarRes = userAvatarRes,
                                        avatarUrl = userAvatarUrl,
                                        isSquareAvatar = isSquareAvatar,
                                        verified = subscriptionTier != SubscriptionTier.FREE,
                                        isGov = subscriptionTier.isGov,
                                        affiliatedOrg = userAffiliatedOrg,
                                        affiliatedOrgAvatarUrl = userAffiliatedOrgAvatarUrl,
                                        timeAgo = "now",
                                        timestampFull = "Just now",
                                        category = "for-you",
                                        body = clean,
                                        views = 1,
                                        likes = 0,
                                        reposts = 0,
                                        parentPostId = lastPostId,
                                        threadRootId = rootPostId,
                                        threadPosition = nextPosition,
                                    )
                                    posts = posts.map { p ->
                                        if (p.id == rootPostId) p.copy(threadChildren = p.threadChildren + newChild) else p
                                    }
                                    val uuidRe = Regex("^[0-9a-fA-F-]{36}$")
                                    if (!isRobolectric && KruzSupabaseClient.isSignedIn && uuidRe.matches(rootPostId)) {
                                        scope.launch {
                                            val row = JSONObject()
                                                .put("author_id", KruzSupabaseClient.currentUserId)
                                                .put("kind", "pulse")
                                                .put("campus", rootPost?.campus ?: campus)
                                                .put("body", clean)
                                                .put("parent_post_id", if (uuidRe.matches(lastPostId)) lastPostId else rootPostId)
                                                .put("thread_root_id", rootPostId)
                                                .put("thread_position", nextPosition)
                                            val inserted = KruzSupabaseClient.insertRow("posts", row)
                                            val realId = inserted?.optString("id")?.takeIf { it.isNotBlank() }
                                            if (realId != null) {
                                                posts = updatePulseOrThreadChild(posts, tempChildId) { it.copy(id = realId) }
                                            }
                                        }
                                    }
                                    showToast("Added to thread")
                                }
                            },
                            topContentPadding = topPad,
                            bottomContentPadding = bottomPad,
                            initialScrollIndex = if (initialPreviewRoute == "pulse_multi_media") 5 else 0,
                            previewPtr = initialPreviewRoute == "pulse_ptr",
                            onOpenPremium = { openPulsePostId = null; activeSheet = "premium" },
                            onToast = ::showToast,
                        )
                    }

                    val renderSquadsFeed: @Composable (androidx.compose.ui.unit.Dp, androidx.compose.ui.unit.Dp) -> Unit = { topPad, bottomPad ->
                        SquadsScreen(
                            threads = threads,
                            communities = communities,
                            isLoading = isHydratingFeed,
                            currentUserHandle = selfHandle,
                            currentUserId = KruzSupabaseClient.currentUserId,
                            showSearch = showSquadSearch,
                            openPostId = openSquadPostId,
                            initialFocusCommentId = openSquadCommentId,
                            focusCommentNonce = commentFocusNonce,
                            initialSelectedCommunity = selectedSquadCommunity,
                            openCommunitySlug = openCommunityPageSlug,
                            initialEditorMode = null,
                            rankingSignals = rankingSignals,
                            rankingEpoch = rankingEpoch,
                            onOpenCommunitySlugChange = { openCommunityPageSlug = it },
                            onOpenPost = { nextId ->
                                openSquadPostId = nextId
                                if (!nextId.isNullOrBlank() && !isRobolectric && KruzSupabaseClient.isSignedIn) {
                                    scope.launch { KruzSupabaseClient.recordPostAnalyticsEvent(nextId, "detail_expand") }
                                }
                            },
                            onOpenPostAnalytics = { postId -> activePostAnalyticsId = postId },
                            onOpenProfile = { handle ->
                                profileHandle = handle
                                profileInitialTab = 0
                                profileInitialEdit = false
                                profileInitialConnectionsTab = null
                                showProfile = true
                            },
                            onSearchHashtag = { tag ->
                                searchInitialQuery = tag
                                searchInitialTab = 1
                                showSearch = true
                            },
                            onComposeInCommunity = { slug ->
                                selectedSquadCommunity = slug
                                composeInitialMode = "squad"
                                showCompose = true
                            },
                            onRequestCreateCommunity = {
                                rootEditingCommunity = null
                                rootCommunityCampus = "ALL"
                                rootCommunityEditorMode = "create"
                            },
                            onRequestEditCommunity = { comm ->
                                rootEditingCommunity = comm
                                rootCommunityCampus = comm.campus
                                rootCommunityEditorMode = "edit"
                            },
                            onEditPost = { sq ->
                                editTarget = com.kruz.app.ui.components.KruzEditTarget(
                                    kind = "squad",
                                    id = sq.id,
                                    body = sq.body,
                                    title = sq.title,
                                    flair = sq.flair,
                                    mediaItems = sq.mediaItems,
                                    linkPreview = sq.linkPreview,
                                    editCount = sq.editCount,
                                )
                            },
                            onEditorOpenChange = { squadEditorOpen = it },
                            onCreateCommunity = { form ->
                                scope.launch {
                                    val iconUrl = form.avatarBytes?.let { KruzSupabaseClient.uploadMedia("communities", "icon.jpg", it) }
                                    val bannerUrl = form.bannerBytes?.let { KruzSupabaseClient.uploadMedia("communities", "banner.jpg", it) }
                                    if (KruzSupabaseClient.isSignedIn) {
                                        KruzSupabaseClient.createCommunity(
                                            slug = form.slug,
                                            name = form.name,
                                            description = form.description,
                                            campus = form.campus,
                                            accentColor = "#FF4F04",
                                            iconUrl = iconUrl,
                                            bannerUrl = bannerUrl,
                                            rules = form.rules,
                                            isPrivate = form.isPrivateOrHidden,
                                        ).onSuccess {
                                            communities = listOf(
                                                CommunityItem(
                                                    slug = form.slug,
                                                    name = form.name,
                                                    description = form.description,
                                                    rules = form.rules,
                                                    campus = form.campus,
                                                    accentHex = 0xFFFF4F04,
                                                    avatarUrl = iconUrl,
                                                    bannerUrl = bannerUrl,
                                                    creatorId = KruzSupabaseClient.currentUserId,
                                                    membersCount = 1,
                                                    joined = true,
                                                    isAdmin = true,
                                                    isPrivate = form.isPrivateOrHidden,
                                                ),
                                            ) + communities
                                            showToast("Created ${form.slug}")
                                        }.onFailure { err ->
                                            showToast(err.message ?: "Could not create community")
                                        }
                                    } else {
                                        showToast("Sign in to create a community")
                                    }
                                }
                            },
                            onUpdateCommunity = { slug, form ->
                                scope.launch {
                                    val iconUrl = form.avatarBytes?.let { KruzSupabaseClient.uploadMedia("communities", "icon.jpg", it) }
                                    val bannerUrl = form.bannerBytes?.let { KruzSupabaseClient.uploadMedia("communities", "banner.jpg", it) }
                                    if (KruzSupabaseClient.isSignedIn) {
                                        KruzSupabaseClient.updateCommunity(
                                            slug = slug,
                                            name = form.name,
                                            description = form.description,
                                            iconUrl = iconUrl,
                                            bannerUrl = bannerUrl,
                                            rules = form.rules,
                                            isPrivate = form.isPrivateOrHidden,
                                        ).onSuccess {
                                            communities = communities.map { c ->
                                                if (c.slug != slug) c
                                                else c.copy(
                                                    name = form.name,
                                                    description = form.description,
                                                    rules = form.rules,
                                                    isPrivate = form.isPrivateOrHidden,
                                                    avatarUrl = iconUrl ?: c.avatarUrl,
                                                    bannerUrl = bannerUrl ?: c.bannerUrl,
                                                )
                                            }
                                            showToast("Updated $slug")
                                        }.onFailure { err ->
                                            showToast(err.message ?: "Could not update community")
                                        }
                                    }
                                }
                            },
                            onToggleJoinCommunity = { slug -> toggleJoinCommunityBySlug(slug) },
                            onVote = voteSquad,
                            onToggleJoin = toggleJoinSquad,
                            onAddComment = { id, body, mask, parentCommentId, linkPreview, mediaUrl ->
                                val tempId = "sc-${System.currentTimeMillis()}"
                                val entry = SquadCommentItem(
                                    id = tempId,
                                    authorId = KruzSupabaseClient.currentUserId.orEmpty(),
                                    author = if (mask) "Anonymous" else selfHandle.ifBlank { "you" },
                                    authorAvatarUrl = if (mask) null else userAvatarUrl,
                                    authorIsSquare = !mask && isSquareAvatar,
                                    authorVerified = !mask && subscriptionTier != SubscriptionTier.FREE,
                                    authorIsGov = !mask && subscriptionTier.isGov,
                                    affiliatedOrg = if (mask) null else userAffiliatedOrg,
                                    affiliatedOrgAvatarUrl = if (mask) null else userAffiliatedOrgAvatarUrl,
                                    campus = campus,
                                    timeAgo = "now",
                                    body = body,
                                    mediaUrl = mediaUrl,
                                    linkPreview = linkPreview,
                                    score = 1,
                                    anonymousMask = mask,
                                )
                                threads = threads.map {
                                    if (it.id == id) {
                                        it.copy(
                                            commentCount = maxOf(it.commentCount, countAllSquadComments(it.comments)) + 1,
                                            comments = if (parentCommentId != null) {
                                                appendSquadCommentTree(it.comments, parentCommentId, entry)
                                            } else {
                                                it.comments + entry
                                            },
                                        )
                                    } else it
                                }
                                if (KruzSupabaseClient.isSignedIn) {
                                    val resolvedParentId = parentCommentId?.let { tempToRealCommentIds[it] ?: it }
                                    scope.launch {
                                        val inserted = KruzSupabaseClient.insertComment(
                                            postId = id,
                                            body = body,
                                            parentId = resolvedParentId,
                                            anonymousMask = mask,
                                            mediaUrl = mediaUrl,
                                            linkPreviewJson = linkPreview?.toJsonObject(),
                                        )
                                        val realId = inserted?.optString("id")?.takeIf { it.isNotBlank() }
                                        if (realId != null) {
                                            tempToRealCommentIds[tempId] = realId
                                            threads = threads.map { t ->
                                                if (t.id == id) {
                                                    t.copy(comments = updateSquadCommentTree(t.comments, tempId) { it.copy(id = realId) })
                                                } else t
                                            }
                                        }
                                    }
                                }
                                showToast(if (mask) "Posted anonymously" else "Comment posted")
                            },
                            onDeleteComment = { postId, commentId, body ->
                                val prevThreads = threads
                                threads = threads.map { t ->
                                    if (t.id != postId) t
                                    else {
                                        val (nextComments, removed) = removeSquadCommentTree(t.comments, commentId)
                                        t.copy(
                                            comments = nextComments,
                                            commentCount = (t.commentCount - removed).coerceAtLeast(countAllSquadComments(nextComments)),
                                        )
                                    }
                                }
                                if (KruzSupabaseClient.isSignedIn) {
                                    val resolvedId = tempToRealCommentIds[commentId] ?: commentId
                                    scope.launch {
                                        val res = KruzSupabaseClient.deleteOwnCommentAny(
                                            commentId = resolvedId,
                                            postId = postId,
                                            body = body,
                                        )
                                        if (!KruzSupabaseClient.isCommentDeleteConfirmed(res)) {
                                            threads = prevThreads
                                            showToast("Could not delete comment")
                                        }
                                    }
                                }
                            },
                            onToggleCommentLike = { postId, commentId ->
                                threads = threads.map { t ->
                                    if (t.id == postId) t.copy(comments = updateSquadCommentTree(t.comments, commentId) { c ->
                                        c.copy(liked = !c.liked, score = (c.score + if (c.liked) -1 else 1).coerceAtLeast(0))
                                    }) else t
                                }
                                if (KruzSupabaseClient.isSignedIn && commentId.length == 36) {
                                    scope.launch { KruzSupabaseClient.toggleCommentEngagement(commentId, "like") }
                                }
                            },
                            onToggleCommentRepost = { postId, commentId ->
                                threads = threads.map { t ->
                                    if (t.id == postId) t.copy(comments = updateSquadCommentTree(t.comments, commentId) { c ->
                                        c.copy(reposted = !c.reposted, reposts = (c.reposts + if (c.reposted) -1 else 1).coerceAtLeast(0))
                                    }) else t
                                }
                                if (KruzSupabaseClient.isSignedIn && commentId.length == 36) {
                                    scope.launch {
                                        KruzSupabaseClient.toggleCommentEngagement(commentId, "repost")
                                        val rcArr = runCatching { KruzSupabaseClient.listFeedRepostedComments(20) }.getOrNull()
                                        if (rcArr != null) feedRepostedComments = parseRepostedCommentItems(rcArr)
                                    }
                                }
                            },
                            onToggleCommentBookmark = { postId, commentId ->
                                var nowSaved = false
                                threads = threads.map { t ->
                                    if (t.id == postId) t.copy(comments = updateSquadCommentTree(t.comments, commentId) { c ->
                                        nowSaved = !c.bookmarked
                                        c.copy(bookmarked = nowSaved)
                                    }) else t
                                }
                                if (KruzSupabaseClient.isSignedIn && commentId.length == 36) {
                                    scope.launch { KruzSupabaseClient.toggleCommentEngagement(commentId, "bookmark") }
                                }
                                showToast(if (nowSaved) "Comment bookmarked" else "Removed from Bookmarks")
                            },
                            onQuoteComment = { sq, c ->
                                val snap = QuotedPostSnapshot(
                                    id = c.id,
                                    authorName = c.author,
                                    handle = c.author.removePrefix("u/"),
                                    campus = c.campus,
                                    initials = c.author.take(2).uppercase(),
                                    accentHex = 0xFF2C2C32,
                                    avatarUrl = if (c.anonymousMask) null else c.authorAvatarUrl,
                                    isSquareAvatar = !c.anonymousMask && c.authorIsSquare,
                                    verified = !c.anonymousMask && c.authorVerified,
                                    isGov = !c.anonymousMask && c.authorIsGov,
                                    affiliatedOrg = if (c.anonymousMask) null else c.affiliatedOrg,
                                    affiliatedOrgAvatarUrl = if (c.anonymousMask) null else c.affiliatedOrgAvatarUrl,
                                    timeAgo = c.timeAgo,
                                    body = c.body,
                                    isComment = true,
                                    parentPostId = sq.id,
                                    parentPostKind = "squad",
                                    parentCommunitySlug = sq.community,
                                )
                                quotedPostForCompose = PulsePostItem(
                                    id = c.id,
                                    authorName = c.author,
                                    handle = c.author.removePrefix("u/"),
                                    campus = c.campus,
                                    initials = c.author.take(2).uppercase(),
                                    accentHex = 0xFF2C2C32,
                                    avatarUrl = if (c.anonymousMask) null else c.authorAvatarUrl,
                                    isSquareAvatar = !c.anonymousMask && c.authorIsSquare,
                                    verified = !c.anonymousMask && c.authorVerified,
                                    isGov = !c.anonymousMask && c.authorIsGov,
                                    affiliatedOrg = if (c.anonymousMask) null else c.affiliatedOrg,
                                    affiliatedOrgAvatarUrl = if (c.anonymousMask) null else c.affiliatedOrgAvatarUrl,
                                    timeAgo = c.timeAgo,
                                    timestampFull = sq.id,
                                    category = "quoted-comment",
                                    body = c.body,
                                    quotedPost = snap,
                                    views = 0,
                                    likes = c.score,
                                    reposts = c.reposts,
                                )
                                composeInitialMode = "Post"
                                showCompose = true
                            },
                            onShareComment = { sq, c ->
                                shareSheetComment = com.kruz.app.media.SharedCommentPayload(
                                    parentPostId = sq.id,
                                    parentPostKind = "squad",
                                    commentId = c.id,
                                    authorName = c.author,
                                    authorHandle = c.author.removePrefix("u/"),
                                    authorAvatarUrl = if (c.anonymousMask) null else c.authorAvatarUrl,
                                    authorIsSquare = !c.anonymousMask && c.authorIsSquare,
                                    authorVerified = !c.anonymousMask && c.authorVerified,
                                    authorIsGov = !c.anonymousMask && c.authorIsGov,
                                    authorAffiliatedOrg = if (c.anonymousMask) null else c.affiliatedOrg,
                                    authorAffiliatedOrgAvatarUrl = if (c.anonymousMask) null else c.affiliatedOrgAvatarUrl,
                                    body = c.body,
                                )
                            },
                            onToggleBookmarkSquad = { id ->
                                val was = threads.find { it.id == id }?.bookmarked == true
                                val nowSaved = !was
                                threads = threads.map { if (it.id == id) it.copy(bookmarked = nowSaved) else it }
                                if (KruzSupabaseClient.isSignedIn) {
                                    scope.launch { KruzSupabaseClient.togglePostEngagement(id, "bookmark", nowSaved) }
                                }
                                showToast(if (was) "Removed from Bookmarks" else "Added to Bookmarks")
                            },
                            onDeletePost = deletePostEverywhere,
                            onOpenPostMarket = ::openMarketForSquadThread,
                            onOpenRepostMenu = { sq -> repostSheetSquad = sq },
                            onOpenShareSheet = { sq -> shareSheetSquadId = sq.id },
                            onUncrosspost = ::handleUncrosspostSquad,
                            topContentPadding = topPad,
                            bottomContentPadding = bottomPad,
                            onToast = ::showToast,
                        )
                    }

                    val chromeHazeState = remember { HazeState() }

                    val renderTopBar: @Composable (HazeState?) -> Unit = { hz ->
                        TopHeaderBar(
                            activeTab = activeTab,
                            unreadNotifs = unreadNotifs,
                            isSquareAvatar = isSquareAvatar,
                            isScrolled = topBarIsScrolled,
                            userAvatarRes = userAvatarRes,
                            userAvatarUrl = userAvatarUrl,
                            userInitials = selfInitials,
                            hazeState = hz,
                            blurEnabled = !isRobolectric,
                            onOpenDrawer = { scope.launch { drawerState.open() } },
                            onCompose = {
                                composeInitialScheduled = null
                                composeInitialDraft = null
                                composeInitialMode = if (activeTab == KruzTab.SQUADS) "Squad" else "Post"
                                showCompose = true
                            },
                            onSearch = {
                                searchInitialTab = 0
                                showSearch = true
                            },
                            onRightAction = {
                                when (activeTab) {
                                    KruzTab.PULSE -> {
                                        activeSheet = "notifications"
                                    }
                                    KruzTab.SQUADS -> {
                                        searchInitialTab = 3
                                        showSearch = true
                                    }
                                    else -> {
                                        composeInitialMode = "Post"
                                        showCompose = true
                                    }
                                }
                            },
                        )
                    }

                    val useElseHaze = isCompact && !isThreadOpen && !isChatRoomOpen && !reelsCommentOpen
                    val floatElseBottomBar = useElseHaze && !imeOpen
                    val elseBottomInset = if (floatElseBottomBar) bottomBarHeightDp else 0.dp

                    val renderBottomChrome: @Composable (HazeState?) -> Unit = { hz ->
                        if (!pipHostState.isInPipMode) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (activeSpace != null && !spaceExpanded && !isFullBleed && !isThreadOpen && !isChatRoomOpen) {
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .then(if (!isCompact) Modifier.widthIn(max = 680.dp) else Modifier)
                                            .fillMaxWidth(),
                                    ) {
                                        SpaceMiniPlayer(
                                            space = activeSpace!!,
                                            expanded = false,
                                            isHost = activeSpace?.hostId?.isNotBlank() == true && activeSpace?.hostId == KruzSupabaseClient.currentUserId,
                                            hazeState = hz,
                                            blurEnabled = !isRobolectric,
                                            onExpandedChange = { spaceExpanded = it },
                                            onLeave = handleLeaveSpace,
                                            onEndSpace = triggerEndActiveSpace,
                                            onRecordingSaved = { sid, audioUrl, durSec ->
                                                updateSpaceAcrossState(sid) {
                                                    it.copy(audioUrl = audioUrl, durationSec = durSec.takeIf { d -> d > 0 } ?: it.durationSec)
                                                }
                                            },
                                            externalRtcConnected = spaceRtcConnected,
                                            externalRtcSpeakingIds = spaceRtcSpeakingIds,
                                            externalIsRecordingAudio = spaceIsRecording,
                                            externalIsSavingReplay = spaceIsSavingReplay,
                                            onSelfMutedChange = { spaceSelfMuted = it },
                                            onStageRoleChange = { spaceRoleIsStage = it },
                                            onMicPermissionChange = { spaceMicPermGranted = it },
                                            manageRtcExternally = true,
                                            onOpenProfile = { h ->
                                                spaceExpanded = false
                                                profileHandle = h.trim().removePrefix("@")
                                                showProfile = true
                                            },
                                            onToast = ::showToast,
                                        )
                                    }
                                }
                            }
                            if (!isFullBleed && !isThreadOpen && !isChatRoomOpen) {
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .then(if (!isCompact) Modifier.widthIn(max = 680.dp) else Modifier)
                                            .fillMaxWidth(),
                                    ) {
                                        KruzSpaceReplayMiniBar(
                                            hazeState = hz,
                                            blurEnabled = !isRobolectric,
                                        )
                                    }
                                }
                            }
                            if (isCompact && !isThreadOpen && !isChatRoomOpen && !reelsCommentOpen && !imeOpen) {
                                BottomTabBar(
                                    activeTab = activeTab,
                                    unreadMessages = chats.sumOf { it.unread },
                                    hazeState = hz,
                                    blurEnabled = !isRobolectric,
                                    onSelectTab = {
                                        openPulsePostId = null
                                        openSquadPostId = null
                                        openCommunityPageSlug = null
                                        chatRoomOpen = false
                                        activeTab = it
                                    },
                                )
                            }
                        }
                        }
                    }

                    if (useFloatingChrome) {
                        Box(modifier = Modifier.fillMaxSize().nestedScroll(chromeNestedScroll)) {
                            Box(modifier = Modifier.fillMaxSize().haze(state = chromeHazeState)) {
                                when (activeTab) {
                                    KruzTab.PULSE -> renderPulseFeed(topBarHeightDp, if (imeOpen) 0.dp else bottomBarHeightDp)
                                    KruzTab.SQUADS -> renderSquadsFeed(topBarHeightDp, if (imeOpen) 0.dp else bottomBarHeightDp)
                                    else -> Unit
                                }
                            }
                            // Uniform frosted-glass status-bar strip matching BottomTabBar when header scrolls away
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(statusTopDp)
                                    .align(Alignment.TopCenter)
                                    .kruzFrostedSurface(
                                        hazeState = chromeHazeState,
                                        palette = palette,
                                        blurEnabled = !isRobolectric,
                                        effectAlpha = { ((chromeHideState.floatValue - 0.55f) / 0.45f).coerceIn(0f, 1f) },
                                    ),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .height(0.5.dp)
                                        .graphicsLayer { alpha = ((chromeHideState.floatValue - 0.55f) / 0.45f).coerceIn(0f, 1f) }
                                        .background(kruzGlassEdgeColor(palette)),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.TopCenter)
                                    .onSizeChanged { if (it.height > 0) topBarHeightPx = it.height.toFloat() }
                                    .offset { IntOffset(0, (-topBarHeightPx * chromeHideState.floatValue).roundToInt()) },
                            ) {
                                renderTopBar(null)
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.BottomCenter)
                                    .onSizeChanged { if (it.height > 0) bottomBarHeightPx = it.height.toFloat() }
                                    .offset { IntOffset(0, (bottomBarHeightPx * chromeHideState.floatValue).roundToInt()) },
                            ) {
                                renderBottomChrome(chromeHazeState)
                            }
                        }
                    } else {
                        Box(modifier = Modifier.fillMaxSize()) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(if (useElseHaze) Modifier.haze(state = chromeHazeState) else Modifier),
                        ) {
                            if (isCompact && !isFullBleed && !isThreadOpen && activeTab != KruzTab.CHAT) {
                                renderTopBar(null)
                            }

                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                when (activeTab) {
                                    KruzTab.PULSE -> renderPulseFeed(if (!isCompact) statusTopDp else 0.dp, elseBottomInset)
                                    KruzTab.SQUADS -> renderSquadsFeed(if (!isCompact) statusTopDp else 0.dp, elseBottomInset)
                                    KruzTab.VIBE -> VibeMatchScreen(
                                        campus = campus,
                                        peers = vibePeers,
                                        bottomChromeInsetDp = elseBottomInset,
                                        currentUserName = userName.ifBlank { "You" },
                                        currentUserHandle = selfHandle,
                                        currentUserAvatarUrl = userAvatarUrl,
                                        currentUserIsSquare = isSquareAvatar,
                                        currentUserVerified = subscriptionTier != SubscriptionTier.FREE,
                                        currentUserIsOrg = subscriptionTier.isOrg,
                                        currentUserIsGov = subscriptionTier.isGov,
                                        currentUserAffiliatedOrg = userAffiliatedOrg,
                                        currentUserAffiliatedOrgAvatarUrl = userAffiliatedOrgAvatarUrl,
                                        initialPhase = if (initialPreviewRoute == "vibe_connected") "connected" else "lobby",
                                        initialMode = if (initialPreviewRoute == "vibe_voice") "voice" else "video",
                                        incomingSessionEvent = vibeSessionEvent,
                                        incomingSessionNonce = vibeSessionNonce,
                                        incomingVibeMessage = vibeMessageEvent,
                                        incomingVibeMessageNonce = vibeMessageNonce,
                                        onOpenDm = { convId ->
                                            if (convId.isNotBlank()) initialOpenChatThreadId = convId
                                            activeTab = KruzTab.CHAT
                                        },
                                        onToast = ::showToast,
                                        onAddFriend = { peer ->
                                            val localThreadId = "ch-vibe-${peer.id}"
                                            if (chats.none { it.peerUserId == peer.id || it.id == localThreadId || it.name == peer.name }) {
                                                chats = listOf(
                                                    ChatThreadItem(
                                                        id = localThreadId,
                                                        type = "dm",
                                                        name = peer.name,
                                                        subtitle = "Matched on VibeMatch · ${peer.campus}",
                                                        initials = peer.initials,
                                                        accentHex = peer.accentHex,
                                                        avatarRes = peer.avatarRes,
                                                        avatarUrl = peer.avatarUrl,
                                                        peerUserId = peer.id,
                                                        peerHandle = peer.handle.takeIf { it.isNotBlank() },
                                                        verified = peer.verified,
                                                        online = true,
                                                        encrypted = true,
                                                        unread = 1,
                                                        lastTime = "now", lastActivityAtMs = System.currentTimeMillis(),
                                                        messages = listOf(
                                                            ChatMessageItem("sys-${System.currentTimeMillis()}", "system", text = "Added ${peer.name} from VibeMatch.", time = "now"),
                                                        ),
                                                    ),
                                                ) + chats
                                            }
                                            showToast("Added ${peer.name} to DMs")
                                            if (!isRobolectric && KruzSupabaseClient.isSignedIn && peer.id.isNotBlank()) {
                                                scope.launch {
                                                    if (peer.handle.isNotBlank()) {
                                                        runCatching { KruzSupabaseClient.toggleFollow(peer.handle) }
                                                    }
                                                    KruzSupabaseClient.startOrGetDm(peer.id).onSuccess { realConvId ->
                                                        if (realConvId.isNotBlank()) {
                                                            chats = chats.map { th ->
                                                                if (th.id == localThreadId || th.peerUserId == peer.id || th.name == peer.name) {
                                                                    th.copy(
                                                                        id = realConvId,
                                                                        peerUserId = peer.id,
                                                                        peerHandle = peer.handle.takeIf { it.isNotBlank() } ?: th.peerHandle,
                                                                    )
                                                                } else th
                                                            }
                                                        }
                                                    }.onFailure { err ->
                                                        showToast(com.kruz.app.util.KruzErrorFormatter.friendly(err, "Added locally — could not sync DM yet."))
                                                    }
                                                }
                                            }
                                        },
                                    )
                                    KruzTab.REELS -> ReelsScreen(
                                        reels = reels,
                                        dataSaver = dataSaver,
                                        bottomChromeInsetDp = elseBottomInset,
                                        initialCommentReelIdx = if (initialPreviewRoute == "tiktok_comments") 0 else null,
                                        initialReelId = openReelId,
                                        initialOpenComments = openReelComments,
                                        initialCommentId = openReelCommentId,
                                        focusCommentNonce = commentFocusNonce,
                                        rankingSignals = rankingSignals,
                                        rankingEpoch = rankingEpoch,
                                        liveViewCounts = liveViewCounts,
                                        onToggleLike = { reelId ->
                                            val nowLiked = reels.find { it.id == reelId }?.liked != true
                                            reels = reels.map {
                                                if (it.id == reelId) it.copy(liked = nowLiked, likes = (it.likes + if (nowLiked) 1 else -1).coerceAtLeast(0)) else it
                                            }
                                            if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                                scope.launch { KruzSupabaseClient.togglePostEngagement(reelId, "like", nowLiked) }
                                            }
                                        },
                                        onCommentSheetOpenChange = { reelsCommentOpen = it },
                                        currentUserId = KruzSupabaseClient.currentUserId,
                                        currentUserHandle = selfHandle,
                                        userAvatarRes = userAvatarRes,
                                        userAvatarUrl = userAvatarUrl,
                                        selfVerified = subscriptionTier != SubscriptionTier.FREE,
                                        selfIsOrg = subscriptionTier.isOrg,
                                        selfIsGov = subscriptionTier.isGov,
                                        repostedReelNotes = repostedReelNotes,
                                        onOpenProfile = { handle ->
                                            profileHandle = handle
                                            profileInitialTab = 0
                                            profileInitialEdit = false
                                            profileInitialConnectionsTab = null
                                            showProfile = true
                                        },
                                        onSearchHashtag = { tag ->
                                            searchInitialQuery = tag
                                            searchInitialTab = 2
                                            showSearch = true
                                        },
                                        onOpenCommunity = { slug ->
                                            val norm = if (slug.startsWith("k/", ignoreCase = true)) slug else "k/$slug"
                                            selectedSquadCommunity = norm
                                            openCommunityPageSlug = norm
                                            activeTab = KruzTab.SQUADS
                                        },
                                        onDeleteReel = deletePostEverywhere,
                                        onOpenPostAnalytics = { postId -> activePostAnalyticsId = postId },
                                        onTipCreator = { reel ->
                                            val h = reel.creatorHandle.trim().removePrefix("@")
                                            if (h.isBlank() || h.equals(selfHandle, ignoreCase = true)) {
                                                showToast("You cannot tip your own reel")
                                            } else if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                                scope.launch {
                                                    val prof = KruzSupabaseClient.fetchProfileByHandle(h)
                                                    val cid = prof?.optString("id").orEmpty()
                                                    if (cid.isNotBlank()) tipTarget = cid to h
                                                    else showToast("Tipping unavailable for this creator")
                                                }
                                            } else {
                                                showToast("Sign in to tip @$h")
                                            }
                                        },
                                        onAddComment = { reelId, text, parentId, anonymousMask, mediaUrl ->
                                            val tempId = "rc-${System.currentTimeMillis()}"
                                            val entry = ReelCommentItem(
                                                id = tempId,
                                                authorId = KruzSupabaseClient.currentUserId.orEmpty(),
                                                user = if (anonymousMask) "Anonymous" else selfHandle.ifBlank { "you" },
                                                initials = if (anonymousMask) "?" else userName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).ifBlank { "K" },
                                                accentHex = if (anonymousMask) 0xFF2C2C32 else 0xFF2E323B,
                                                avatarRes = if (anonymousMask) null else userAvatarRes,
                                                avatarUrl = if (anonymousMask) null else userAvatarUrl,
                                                text = text,
                                                mediaUrl = mediaUrl,
                                                timeAgo = "now",
                                                likes = 0,
                                                isVerified = !anonymousMask && subscriptionTier != SubscriptionTier.FREE,
                                                isOrg = !anonymousMask && subscriptionTier.isOrg,
                                                isGov = !anonymousMask && subscriptionTier.isGov,
                                                affiliatedOrg = if (anonymousMask) null else userAffiliatedOrg,
                                                affiliatedOrgAvatarUrl = if (anonymousMask) null else userAffiliatedOrgAvatarUrl,
                                                anonymousMask = anonymousMask,
                                            )
                                            val normalizedParentId = parentId?.let { pid ->
                                                val reelObj = reels.firstOrNull { it.id == reelId }
                                                val topParent = reelObj?.comments?.firstOrNull { c ->
                                                    c.id == pid || c.replies.any { it.id == pid }
                                                }?.id ?: pid
                                                topParent
                                            }
                                            reels = reels.map { r ->
                                                if (r.id != reelId) r
                                                else r.copy(
                                                    commentCount = maxOf(r.commentCount, countAllReelComments(r.comments)) + 1,
                                                    comments = if (normalizedParentId != null) {
                                                        appendReelReplyTree(r.comments, normalizedParentId, entry)
                                                    } else {
                                                        r.comments + entry
                                                    },
                                                )
                                            }
                                            if (KruzSupabaseClient.isSignedIn) {
                                                val resolvedParentId = normalizedParentId?.let { tempToRealCommentIds[it] ?: it }
                                                scope.launch {
                                                    val inserted = KruzSupabaseClient.insertComment(
                                                        postId = reelId,
                                                        body = text,
                                                        parentId = resolvedParentId,
                                                        anonymousMask = anonymousMask,
                                                        mediaUrl = mediaUrl,
                                                    )
                                                    val realId = inserted?.optString("id")?.takeIf { it.isNotBlank() }
                                                    if (realId != null) {
                                                        tempToRealCommentIds[tempId] = realId
                                                        reels = reels.map { r ->
                                                            if (r.id != reelId) r
                                                            else r.copy(
                                                                comments = r.comments.map { c ->
                                                                    if (c.id == tempId) c.copy(id = realId)
                                                                    else c.copy(replies = c.replies.map { rep -> if (rep.id == tempId) rep.copy(id = realId) else rep })
                                                                },
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        },
                                        onEditComment = { reelId, commentId, newText ->
                                            val prevReels = reels
                                            reels = reels.map { r ->
                                                if (r.id != reelId) r
                                                else r.copy(
                                                    comments = r.comments.map { c ->
                                                        if (c.id == commentId) c.copy(text = newText)
                                                        else c.copy(replies = c.replies.map { rep -> if (rep.id == commentId) rep.copy(text = newText) else rep })
                                                    },
                                                )
                                            }
                                            if (KruzSupabaseClient.isSignedIn) {
                                                val resolvedId = tempToRealCommentIds[commentId] ?: commentId
                                                scope.launch {
                                                    val res = KruzSupabaseClient.editOwnComment(resolvedId, newText)
                                                    if (res.isFailure) {
                                                        reels = prevReels
                                                        showToast(res.exceptionOrNull()?.message?.takeIf { it.isNotBlank() } ?: "Could not update comment")
                                                    } else {
                                                        showToast("Comment updated")
                                                    }
                                                }
                                            }
                                        },
                                        onDeleteComment = { reelId, commentId, body ->
                                            val prevReels = reels
                                            reels = reels.map { r ->
                                                if (r.id != reelId) r
                                                else {
                                                    val (filtered, removed) = removeReelCommentTree(r.comments, commentId)
                                                    r.copy(
                                                        comments = filtered,
                                                        commentCount = (r.commentCount - removed).coerceAtLeast(countAllReelComments(filtered)),
                                                    )
                                                }
                                            }
                                            if (KruzSupabaseClient.isSignedIn) {
                                                val resolvedId = tempToRealCommentIds[commentId] ?: commentId
                                                scope.launch {
                                                    val res = KruzSupabaseClient.deleteOwnCommentAny(
                                                        commentId = resolvedId,
                                                        postId = reelId,
                                                        body = body,
                                                    )
                                                    if (!KruzSupabaseClient.isCommentDeleteConfirmed(res)) {
                                                        reels = prevReels
                                                        showToast("Could not delete comment")
                                                    } else {
                                                        showToast("Comment deleted")
                                                    }
                                                }
                                            } else {
                                                showToast("Comment deleted")
                                            }
                                        },
                                        onToggleCommentLike = { reelId, commentId ->
                                            reels = reels.map { r ->
                                                if (r.id != reelId) r
                                                else r.copy(
                                                    comments = r.comments.map { c ->
                                                        if (c.id == commentId) c.copy(liked = !c.liked, likes = (c.likes + if (c.liked) -1 else 1).coerceAtLeast(0))
                                                        else c.copy(replies = c.replies.map { rep -> if (rep.id == commentId) rep.copy(liked = !rep.liked, likes = (rep.likes + if (rep.liked) -1 else 1).coerceAtLeast(0)) else rep })
                                                    },
                                                )
                                            }
                                            if (KruzSupabaseClient.isSignedIn && commentId.length == 36) {
                                                scope.launch { KruzSupabaseClient.toggleCommentEngagement(commentId, "like") }
                                            }
                                        },
                                        onToggleCommentRepost = { reelId, commentId ->
                                            reels = reels.map { r ->
                                                if (r.id != reelId) r
                                                else r.copy(
                                                    comments = r.comments.map { c ->
                                                        if (c.id == commentId) c.copy(reposted = !c.reposted, reposts = (c.reposts + if (c.reposted) -1 else 1).coerceAtLeast(0))
                                                        else c.copy(replies = c.replies.map { rep -> if (rep.id == commentId) rep.copy(reposted = !rep.reposted, reposts = (rep.reposts + if (rep.reposted) -1 else 1).coerceAtLeast(0)) else rep })
                                                    },
                                                )
                                            }
                                            if (KruzSupabaseClient.isSignedIn && commentId.length == 36) {
                                                scope.launch {
                                                    KruzSupabaseClient.toggleCommentEngagement(commentId, "repost")
                                                    val rcArr = runCatching { KruzSupabaseClient.listFeedRepostedComments(20) }.getOrNull()
                                                    if (rcArr != null) feedRepostedComments = parseRepostedCommentItems(rcArr)
                                                }
                                            }
                                        },
                                        onToggleCommentBookmark = { reelId, commentId ->
                                            var nowSaved = false
                                            reels = reels.map { r ->
                                                if (r.id != reelId) r
                                                else r.copy(
                                                    comments = r.comments.map { c ->
                                                        if (c.id == commentId) {
                                                            nowSaved = !c.bookmarked
                                                            c.copy(bookmarked = nowSaved)
                                                        } else c.copy(replies = c.replies.map { rep ->
                                                            if (rep.id == commentId) {
                                                                nowSaved = !rep.bookmarked
                                                                rep.copy(bookmarked = nowSaved)
                                                            } else rep
                                                        })
                                                    },
                                                )
                                            }
                                            if (KruzSupabaseClient.isSignedIn && commentId.length == 36) {
                                                scope.launch { KruzSupabaseClient.toggleCommentEngagement(commentId, "bookmark") }
                                            }
                                            showToast(if (nowSaved) "Comment bookmarked" else "Removed from Bookmarks")
                                        },
                                        onQuoteComment = { reel, c ->
                                            val snap = QuotedPostSnapshot(
                                                id = c.id,
                                                authorName = c.user,
                                                handle = c.user.removePrefix("@"),
                                                campus = reel.campus,
                                                initials = c.initials,
                                                accentHex = c.accentHex,
                                                avatarRes = c.avatarRes,
                                                avatarUrl = c.avatarUrl,
                                                isSquareAvatar = c.isOrg,
                                                verified = c.isVerified,
                                                isGov = c.isGov,
                                                affiliatedOrg = c.affiliatedOrg,
                                                affiliatedOrgAvatarUrl = c.affiliatedOrgAvatarUrl,
                                                timeAgo = c.timeAgo,
                                                body = c.text,
                                                isComment = true,
                                                parentPostId = reel.id,
                                                parentPostKind = "reel",
                                            )
                                            quotedPostForCompose = PulsePostItem(
                                                id = c.id,
                                                authorName = c.user,
                                                handle = c.user.removePrefix("@"),
                                                campus = reel.campus,
                                                initials = c.initials,
                                                accentHex = c.accentHex,
                                                avatarRes = c.avatarRes,
                                                avatarUrl = c.avatarUrl,
                                                isSquareAvatar = c.isOrg,
                                                verified = c.isVerified,
                                                isGov = c.isGov,
                                                affiliatedOrg = c.affiliatedOrg,
                                                affiliatedOrgAvatarUrl = c.affiliatedOrgAvatarUrl,
                                                timeAgo = c.timeAgo,
                                                timestampFull = reel.id,
                                                category = "quoted-comment",
                                                body = c.text,
                                                quotedPost = snap,
                                                views = 0,
                                                likes = c.likes,
                                                reposts = c.reposts,
                                            )
                                            composeInitialMode = "Post"
                                            showCompose = true
                                        },
                                        onShareComment = { reel, c ->
                                            shareSheetComment = com.kruz.app.media.SharedCommentPayload(
                                                parentPostId = reel.id,
                                                parentPostKind = "reel",
                                                commentId = c.id,
                                                authorName = c.user,
                                                authorHandle = c.user.removePrefix("@"),
                                                authorAvatarUrl = c.avatarUrl,
                                                authorIsSquare = c.isOrg,
                                                authorVerified = c.isVerified,
                                                authorIsGov = c.isGov,
                                                authorAffiliatedOrg = c.affiliatedOrg,
                                                authorAffiliatedOrgAvatarUrl = c.affiliatedOrgAvatarUrl,
                                                body = c.text,
                                            )
                                        },
                                        onToggleBookmark = { id ->
                                            val was = reels.find { it.id == id }?.bookmarked == true
                                            val nowSaved = !was
                                            reels = reels.map { if (it.id == id) it.copy(bookmarked = nowSaved) else it }
                                            if (KruzSupabaseClient.isSignedIn) {
                                                scope.launch { KruzSupabaseClient.togglePostEngagement(id, "bookmark", nowSaved) }
                                            }
                                            showToast(if (was) "Removed from Bookmarks" else "Added to Bookmarks")
                                        },
                                        onOpenPostMarket = ::openMarketForReel,
                                        onOpenShareSheet = { r -> shareSheetReelId = r.id },
                                        onToggleReelRepost = { r ->
                                            val isRep = repostedReelNotes.containsKey(r.id)
                                            setReelRepostState(r.id, !isRep)
                                            showToast(if (isRep) "Removed repost" else "Reposted · Tap pill to add a thought")
                                        },
                                        onOpenRepostNote = { r -> repostNoteReelId = r.id },
                                        onToast = ::showToast,
                                    )
                                    KruzTab.CHAT -> ChatHubScreen(
                                        threads = chats,
                                        servers = discordServers,
                                        bottomChromeInsetDp = elseBottomInset,
                                        isLoading = isHydratingFeed,
                                        currentUserName = userName.ifBlank { "You" },
                                        currentUserHandle = selfHandle,
                                        currentUserTier = subscriptionTier,
                                        currentUserAffiliatedOrg = userAffiliatedOrg,
                                        currentUserAffiliatedOrgAvatarUrl = userAffiliatedOrgAvatarUrl,
                                        isRoomReportedOpen = chatRoomOpen,
                                        typingByConversation = typingByConversation,
                                        onTypingSignal = { cid, isTyping ->
                                            realtimeClientRef?.sendTypingBroadcast(
                                                conversationId = cid,
                                                name = userName.ifBlank { selfHandle.ifBlank { "You" } },
                                                handle = selfHandle,
                                                avatarUrl = userAvatarUrl,
                                                isTyping = isTyping,
                                            )
                                        },
                                        onEnterChatRoom = { cid ->
                                            activeChatThreadId = cid
                                            com.kruz.app.push.KruzNotificationHelper.cancelTypingNotification(ctx, cid)
                                            realtimeClientRef?.joinTypingChannel(cid)
                                            if (!isRobolectric && KruzSupabaseClient.isSignedIn && cid.length == 36) {
                                                scope.launch {
                                                    KruzSupabaseClient.markConversationRead(cid)
                                                    syncConversationMessages(cid, 80)
                                                }
                                            }
                                        },
                                        onLeaveChatRoom = { cid ->
                                            if (activeChatThreadId == cid) activeChatThreadId = null
                                            realtimeClientRef?.leaveTypingChannel(cid)
                                        },
                                        onRefreshChats = {
                                            if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                                feedRefreshNonce += 1
                                            }
                                        },
                                        onToggleJoinAlerts = { tid, enabled ->
                                            val cur = chats.firstOrNull { it.id == tid } ?: return@ChatHubScreen
                                            val prevVal = cur.notifyMemberJoins
                                            chats = chats.map { if (it.id == tid) it.copy(notifyMemberJoins = enabled) else it }
                                            if (!isRobolectric && KruzSupabaseClient.isSignedIn && tid.length == 36) {
                                                scope.launch {
                                                    KruzSupabaseClient.setGroupJoinNotifications(tid, enabled).onSuccess { res ->
                                                        if (!res.optBoolean("ok", true)) {
                                                            chats = chats.map { if (it.id == tid) it.copy(notifyMemberJoins = prevVal) else it }
                                                            showToast("Could not update member alert setting.")
                                                        } else {
                                                            showToast(if (enabled) "New member alerts enabled" else "New member alerts turned off")
                                                        }
                                                    }.onFailure {
                                                        chats = chats.map { if (it.id == tid) it.copy(notifyMemberJoins = prevVal) else it }
                                                        showToast("Could not update member alert setting.")
                                                    }
                                                }
                                            } else {
                                                showToast(if (enabled) "New member alerts enabled" else "New member alerts turned off")
                                            }
                                        },
                                        onSetGroupSlowMode = { tid, seconds ->
                                            val cur = chats.firstOrNull { it.id == tid } ?: return@ChatHubScreen
                                            val prevVal = cur.slowModeSeconds
                                            chats = chats.map { if (it.id == tid) it.copy(slowModeSeconds = seconds) else it }
                                            val label = if (seconds <= 0) "Slow mode turned off" else "Slow mode set to ${com.kruz.app.model.formatSlowModeLabel(seconds)}"
                                            if (!isRobolectric && KruzSupabaseClient.isSignedIn && tid.length == 36) {
                                                scope.launch {
                                                    KruzSupabaseClient.setGroupSlowMode(tid, seconds).onSuccess { res ->
                                                        if (!res.optBoolean("ok", true)) {
                                                            chats = chats.map { if (it.id == tid) it.copy(slowModeSeconds = prevVal) else it }
                                                            showToast(res.optString("error").ifBlank { "Could not update slow mode." })
                                                        } else {
                                                            showToast(label)
                                                        }
                                                    }.onFailure { err ->
                                                        chats = chats.map { if (it.id == tid) it.copy(slowModeSeconds = prevVal) else it }
                                                        showToast(KruzSupabaseClient.toFriendlyErrorMessage(err, "Could not update slow mode."))
                                                    }
                                                }
                                            } else {
                                                showToast(label)
                                            }
                                        },
                                        onTogglePinThread = { tid ->
                                            val cur = chats.firstOrNull { it.id == tid } ?: return@ChatHubScreen
                                            if (cur.isGlobalSquare) {
                                                showToast("The Square stays pinned at the top.")
                                                return@ChatHubScreen
                                            }
                                            val nextPinned = !cur.pinned
                                            val maxPins = subscriptionTier.maxPinnedChats()
                                            if (nextPinned && chats.count { it.pinned && !it.isGlobalSquare } >= maxPins) {
                                                showToast("You can pin up to $maxPins chats on ${subscriptionTier.label}. Upgrade for more.")
                                                return@ChatHubScreen
                                            }
                                            chats = chats.map { if (it.id == tid) it.copy(pinned = nextPinned) else it }
                                            if (!isRobolectric && KruzSupabaseClient.isSignedIn && tid.length == 36) {
                                                scope.launch {
                                                    KruzSupabaseClient.togglePinConversation(tid).onSuccess { res ->
                                                        if (!res.optBoolean("ok", true)) {
                                                            chats = chats.map { if (it.id == tid) it.copy(pinned = !nextPinned) else it }
                                                            val lim = res.optInt("limit", maxPins)
                                                            showToast("Pin limit reached ($lim chats). Upgrade for more.")
                                                        } else {
                                                            showToast(if (nextPinned) "Chat pinned" else "Chat unpinned")
                                                        }
                                                    }.onFailure {
                                                        chats = chats.map { if (it.id == tid) it.copy(pinned = !nextPinned) else it }
                                                        showToast("Could not update pinned chat")
                                                    }
                                                }
                                            } else {
                                                showToast(if (nextPinned) "Chat pinned" else "Chat unpinned")
                                            }
                                        },
                                        onTogglePinMessage = { tid, mid ->
                                            val cur = chats.firstOrNull { it.id == tid } ?: return@ChatHubScreen
                                            val already = cur.pinnedMessageIds.contains(mid)
                                            val maxPins = subscriptionTier.maxPinnedMessages()
                                            if (!already && cur.pinnedMessageIds.size >= maxPins) {
                                                showToast("You can pin up to $maxPins messages on ${subscriptionTier.label}. Upgrade for more.")
                                                return@ChatHubScreen
                                            }
                                            val nextIds = if (already) cur.pinnedMessageIds - mid else listOf(mid) + cur.pinnedMessageIds
                                            chats = chats.map { if (it.id == tid) it.copy(pinnedMessageIds = nextIds) else it }
                                            if (!isRobolectric && KruzSupabaseClient.isSignedIn && tid.length == 36 && mid.length == 36) {
                                                scope.launch {
                                                    KruzSupabaseClient.togglePinMessage(tid, mid).onSuccess { res ->
                                                        if (!res.optBoolean("ok", true)) {
                                                            chats = chats.map { if (it.id == tid) it.copy(pinnedMessageIds = cur.pinnedMessageIds) else it }
                                                            val lim = res.optInt("limit", maxPins)
                                                            showToast("Pin limit reached ($lim messages). Upgrade for more.")
                                                        } else {
                                                            showToast(if (already) "Message unpinned" else "Message pinned")
                                                        }
                                                    }.onFailure {
                                                        chats = chats.map { if (it.id == tid) it.copy(pinnedMessageIds = cur.pinnedMessageIds) else it }
                                                        showToast("Could not update pinned message")
                                                    }
                                                }
                                            } else {
                                                showToast(if (already) "Message unpinned" else "Message pinned")
                                            }
                                        },
                                        onOpenStoryReply = { storyId, authorHandle, fallbackMediaUrl, fallbackIsVideo, fallbackAuthorName, fallbackCaption ->
                                            val allGroups = buildList {
                                                selfStory?.takeIf { it.slides.isNotEmpty() }?.let { add(it) }
                                                addAll(stories)
                                            }
                                            var hitGroupIdx = -1
                                            var hitSlideIdx = 0
                                            if (storyId.isNotBlank()) {
                                                allGroups.forEachIndexed { gi, g ->
                                                    val si = g.slides.indexOfFirst { it.id == storyId }
                                                    if (si >= 0) { hitGroupIdx = gi; hitSlideIdx = si }
                                                }
                                            }
                                            if (hitGroupIdx < 0 && authorHandle.isNotBlank()) {
                                                val clean = authorHandle.removePrefix("@")
                                                hitGroupIdx = allGroups.indexOfFirst { it.handle.equals(clean, ignoreCase = true) }
                                            }
                                            if (hitGroupIdx >= 0) {
                                                val g = allGroups[hitGroupIdx]
                                                openStorySlideIdx = hitSlideIdx
                                                openStoryIdx = when {
                                                    selfStory?.slides?.isNotEmpty() == true && hitGroupIdx == 0 -> -1
                                                    selfStory?.slides?.isNotEmpty() == true -> hitGroupIdx - 1
                                                    else -> hitGroupIdx
                                                }
                                            } else if (!fallbackMediaUrl.isNullOrBlank()) {
                                                openMediaPayload = KruzMediaViewerPayload(
                                                    items = listOf(PostMediaItem(url = fallbackMediaUrl, isVideo = fallbackIsVideo)),
                                                    authorName = fallbackAuthorName.ifBlank { authorHandle.ifBlank { "Story" } },
                                                    authorHandle = authorHandle,
                                                    caption = fallbackCaption,
                                                    isChatMedia = true,
                                                )
                                            } else {
                                                showToast("This story has expired")
                                            }
                                        },
                                        onLoadMessageReaders = { msgId ->
                                            if (isRobolectric || !KruzSupabaseClient.isSignedIn || msgId.length != 36) {
                                                0 to emptyList()
                                            } else {
                                                KruzSupabaseClient.listMessageReaders(msgId).getOrNull()?.let { (total, arr) ->
                                                    val readers = buildList {
                                                        for (ri in 0 until arr.length()) {
                                                            val ro = arr.optJSONObject(ri) ?: continue
                                                            val rTierRaw = KruzSupabaseClient.optClean(ro, "account_tier") ?: "free"
                                                            val rTier = parseTier(rTierRaw)
                                                            val rHandle = KruzSupabaseClient.optClean(ro, "handle").orEmpty()
                                                            add(
                                                                MessageReaderItem(
                                                                    userId = ro.optString("user_id"),
                                                                    handle = rHandle,
                                                                    displayName = KruzSupabaseClient.optClean(ro, "display_name") ?: rHandle,
                                                                    avatarUrl = KruzSupabaseClient.optClean(ro, "avatar_url"),
                                                                    isSquareAvatar = rTier.isOrg && KruzSupabaseClient.optClean(ro, "avatar_shape") == "square",
                                                                    verified = rTier != SubscriptionTier.FREE,
                                                                    isGov = rTier.isGov,
                                                                    affiliatedOrg = KruzSupabaseClient.optClean(ro, "affiliated_org"),
                                                                    affiliatedOrgAvatarUrl = KruzSupabaseClient.optClean(ro, "affiliated_org_avatar_url"),
                                                                    readAt = fmtRelativeTime(KruzSupabaseClient.optClean(ro, "read_at")),
                                                                ),
                                                            )
                                                        }
                                                    }
                                                    total to readers
                                                } ?: (0 to emptyList())
                                            }
                                        },
                                        initialThreadId = initialOpenChatThreadId ?: if (initialPreviewRoute in listOf("chat_room", "chat_room_scrolled", "chat_dm_info", "chat_msg_actions")) chats.firstOrNull()?.id else null,
                                        onConsumeInitialThreadId = { initialOpenChatThreadId = null },
                                        initialScrollTop = initialPreviewRoute == "chat_room_scrolled",
                                        initialShowInfo = initialPreviewRoute == "chat_dm_info",
                                        initialActionMsgId = if (initialPreviewRoute == "chat_msg_actions") "m2" else null,
                                        initialGroupEditorMode = if (initialPreviewRoute == "create_group") "create" else null,
                                        initialShowJoinSheet = initialPreviewRoute == "join_group",
                                        feedPosts = posts,
                                        feedSquads = threads,
                                        campus = campus,
                                        onOpenSharedPost = { pid, kind ->
                                            chatRoomOpen = false
                                            openContentTarget(pid, null, kind, null)
                                        },
                                        onSendMoneyInChat = { thread ->
                                            val h = (thread.peerHandle ?: "").trim().removePrefix("@")
                                            if (h.isBlank()) {
                                                showToast("Open a direct message to send money")
                                            } else {
                                                chatSendTarget = h to thread.id
                                            }
                                        },
                                        onOpenWallet = {
                                            activeSheet = "wallet"
                                        },
                                        onSendAttachment = { threadId, text, mediaUrl, mediaType, isVoiceNote, voiceDuration, attachment, isServer, serverId, channelId ->
                                            val newMsgId = "m-${System.currentTimeMillis()}"
                                            val nowIso = utcNowIso()
                                            val previewLabel = when {
                                                isVoiceNote -> "Voice note (${voiceDuration ?: "0:01"})"
                                                mediaType == "sticker" || attachment?.kind == "sticker" -> "Sticker"
                                                mediaType == "gif" -> "GIF"
                                                mediaType == "image" -> "Photo"
                                                mediaType == "video" -> "Video"
                                                attachment?.kind == "location" -> "Location: ${attachment.label ?: "Pin"}"
                                                attachment?.kind == "post" -> "Shared a post"
                                                else -> text
                                            }
                                            val msgItem = ChatMessageItem(
                                                id = newMsgId,
                                                sender = "me",
                                                senderName = userName,
                                                text = text,
                                                time = "now",
                                                isVoiceNote = isVoiceNote,
                                                voiceDuration = voiceDuration,
                                                mediaUrl = mediaUrl,
                                                mediaType = mediaType,
                                                attachment = attachment,
                                                status = "sent",
                                                createdAtIso = nowIso,
                                            )
                                            if (isServer && serverId != null && channelId != null) {
                                                discordServers = discordServers.map { srv ->
                                                    if (srv.id != serverId) srv
                                                    else srv.copy(channels = srv.channels.map { ch ->
                                                        if (ch.id != channelId) ch else ch.copy(messages = ch.messages + msgItem)
                                                    })
                                                }
                                            } else {
                                                val peerUid = chats.find { it.id == threadId }?.peerUserId
                                                chats = chats.map { t ->
                                                    if (t.id != threadId) t
                                                    else t.copy(subtitle = previewLabel, lastTime = "now", lastActivityAtMs = System.currentTimeMillis(), messages = t.messages + msgItem)
                                                }
                                                if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                                    scope.launch {
                                                        val targetConvId = if (threadId.length == 36) threadId
                                                        else peerUid?.takeIf { it.length == 36 }?.let { KruzSupabaseClient.startOrGetDm(it).getOrNull()?.takeIf { r -> r.length == 36 } }
                                                        if (targetConvId == null) {
                                                            chats = chats.map { t ->
                                                                if (t.id != threadId) t
                                                                else t.copy(messages = t.messages.filterNot { m -> m.id == newMsgId })
                                                            }
                                                            showToast("Could not send message. Please try again.")
                                                            return@launch
                                                        }
                                                        KruzSupabaseClient.sendMessageDetailed(
                                                            conversationId = targetConvId,
                                                            body = text,
                                                            mediaUrl = mediaUrl,
                                                            mediaType = mediaType,
                                                            isVoiceNote = isVoiceNote,
                                                            voiceDuration = voiceDuration,
                                                            attachment = attachment?.let(::chatAttachmentToJson),
                                                        ).onSuccess { inserted ->
                                                            val realId = inserted.optString("id").takeIf { it.isNotBlank() }
                                                            val realCreatedAt = inserted.optString("created_at").takeIf { it.isNotBlank() } ?: nowIso
                                                            if (realId != null) {
                                                                chats = chats.map { t ->
                                                                    if (t.id != threadId && t.id != targetConvId) t
                                                                    else {
                                                                        val nextMsgs = if (t.messages.any { m -> m.id == realId }) {
                                                                            t.messages.filterNot { m -> m.id == newMsgId }
                                                                        } else {
                                                                            t.messages.map { m ->
                                                                                if (m.id == newMsgId) m.copy(id = realId, createdAtIso = realCreatedAt) else m
                                                                            }
                                                                        }
                                                                        t.copy(id = targetConvId, messages = nextMsgs)
                                                                    }
                                                                }
                                                            }
                                                        }.onFailure { err ->
                                                            chats = chats.map { t ->
                                                                if (t.id != threadId && t.id != targetConvId) t
                                                                else t.copy(messages = t.messages.filterNot { m -> m.id == newMsgId })
                                                            }
                                                            val rawErr = err.message.orEmpty()
                                                            val cleanMsg = when {
                                                                rawErr.contains("dm_request_media_disabled") -> "Recipient only accepts text in message requests."
                                                                rawErr.contains("group_slow_mode") -> rawErr.replace(Regex("^.*group_slow_mode:\\s*", RegexOption.IGNORE_CASE), "")
                                                                rawErr.contains("square_slow_mode") -> rawErr.replace(Regex("^.*square_slow_mode:\\s*", RegexOption.IGNORE_CASE), "")
                                                                rawErr.contains("square_muted") -> "You are currently timed out in The Square."
                                                                rawErr.contains("square_read_only") -> "The Square is currently read-only."
                                                                rawErr.contains("square_banned") -> "You have been removed from The Square."
                                                                else -> "Could not send message. Please try again."
                                                            }
                                                            showToast(cleanMsg)
                                                        }
                                                    }
                                                }
                                            }
                                        },
                                        onCreateGroup = { form ->
                                            scope.launch {
                                                if (!KruzSupabaseClient.isSignedIn) {
                                                    showToast("Sign in to create a group chat")
                                                    return@launch
                                                }
                                                val avatarUrl = form.avatarBytes?.let { KruzSupabaseClient.uploadMedia("groups", "avatar.jpg", it) }
                                                val bannerUrl = form.bannerBytes?.let { KruzSupabaseClient.uploadMedia("groups", "banner.jpg", it) }
                                                KruzSupabaseClient.createGroupChat(
                                                    title = form.name,
                                                    description = form.description,
                                                    rules = form.rules,
                                                    avatarUrl = avatarUrl,
                                                    bannerUrl = bannerUrl,
                                                    accentColor = "#FF4F04",
                                                    isPublic = form.isPrivateOrHidden,
                                                ).onSuccess { obj ->
                                                    val gid = obj.optString("id")
                                                    val code = KruzSupabaseClient.optClean(obj, "invite_code")
                                                    chats = listOf(
                                                        ChatThreadItem(
                                                            id = gid,
                                                            type = "group",
                                                            name = form.name,
                                                            subtitle = form.description.ifBlank { "Group created" },
                                                            initials = form.name.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "GC" },
                                                            accentHex = 0xFFFF4F04,
                                                            avatarUrl = avatarUrl,
                                                            bannerUrl = bannerUrl,
                                                            description = form.description,
                                                            rules = form.rules,
                                                            inviteCode = code,
                                                            isPublic = form.isPrivateOrHidden,
                                                            isAdmin = true,
                                                            creatorId = KruzSupabaseClient.currentUserId,
                                                            memberCount = 1,
                                                            encrypted = false,
                                                            unread = 0,
                                                            lastTime = "now", lastActivityAtMs = System.currentTimeMillis(),
                                                            messages = listOf(ChatMessageItem("sys-${System.currentTimeMillis()}", "system", text = "Created group ${form.name}.", time = "now")),
                                                        ),
                                                    ) + chats
                                                    showToast("Group created${if (code != null) " ($code)" else ""}")
                                                }.onFailure { err ->
                                                    showToast(err.message ?: "Could not create group")
                                                }
                                            }
                                        },
                                        onUpdateGroup = { groupId, form ->
                                            scope.launch {
                                                if (!KruzSupabaseClient.isSignedIn) return@launch
                                                val avatarUrl = form.avatarBytes?.let { KruzSupabaseClient.uploadMedia("groups", "avatar.jpg", it) }
                                                val bannerUrl = form.bannerBytes?.let { KruzSupabaseClient.uploadMedia("groups", "banner.jpg", it) }
                                                KruzSupabaseClient.updateGroupChat(
                                                    conversationId = groupId,
                                                    title = form.name,
                                                    description = form.description,
                                                    rules = form.rules,
                                                    avatarUrl = avatarUrl,
                                                    bannerUrl = bannerUrl,
                                                    isPublic = form.isPrivateOrHidden,
                                                ).onSuccess {
                                                    chats = chats.map { t ->
                                                        if (t.id != groupId) t
                                                        else t.copy(
                                                            name = form.name,
                                                            description = form.description,
                                                            rules = form.rules,
                                                            isPublic = form.isPrivateOrHidden,
                                                            avatarUrl = avatarUrl ?: t.avatarUrl,
                                                            bannerUrl = bannerUrl ?: t.bannerUrl,
                                                        )
                                                    }
                                                    showToast("Group updated")
                                                }.onFailure { err ->
                                                    showToast(err.message ?: "Could not update group")
                                                }
                                            }
                                        },
                                        onJoinGroupByCode = { code ->
                                            scope.launch {
                                                if (!KruzSupabaseClient.isSignedIn) {
                                                    showToast("Sign in to join groups")
                                                    return@launch
                                                }
                                                KruzSupabaseClient.joinGroupChat(inviteCode = code).onSuccess { obj ->
                                                    val gid = obj.optString("id")
                                                    val title = KruzSupabaseClient.optClean(obj, "title") ?: "Group"
                                                    if (chats.none { it.id == gid }) {
                                                        chats = listOf(
                                                            ChatThreadItem(
                                                                id = gid,
                                                                type = "group",
                                                                name = title,
                                                                subtitle = KruzSupabaseClient.optClean(obj, "description") ?: "Joined group",
                                                                initials = title.take(2).uppercase(),
                                                                accentHex = 0xFFFF4F04,
                                                                avatarUrl = KruzSupabaseClient.optClean(obj, "avatar_url"),
                                                                bannerUrl = KruzSupabaseClient.optClean(obj, "banner_url"),
                                                                description = KruzSupabaseClient.optClean(obj, "description").orEmpty(),
                                                                inviteCode = KruzSupabaseClient.optClean(obj, "invite_code"),
                                                                isPublic = obj.optBoolean("is_public", true),
                                                                isAdmin = obj.optBoolean("is_admin", false),
                                                                memberCount = obj.optInt("members_count", 1),
                                                                encrypted = false,
                                                                unread = 0,
                                                                lastTime = "now", lastActivityAtMs = System.currentTimeMillis(),
                                                            ),
                                                        ) + chats
                                                    }
                                                    showToast("Joined $title")
                                                }.onFailure { err ->
                                                    showToast(err.message ?: "Invalid invite code")
                                                }
                                            }
                                        },
                                        onJoinPublicGroup = { grp ->
                                            scope.launch {
                                                if (!KruzSupabaseClient.isSignedIn) {
                                                    showToast("Sign in to join groups")
                                                    return@launch
                                                }
                                                KruzSupabaseClient.joinGroupChat(conversationId = grp.id).onSuccess {
                                                    if (chats.none { it.id == grp.id }) {
                                                        chats = listOf(grp.copy(memberCount = grp.memberCount + 1, lastTime = "now")) + chats
                                                    }
                                                    showToast("Joined ${grp.name}")
                                                }.onFailure { err ->
                                                    showToast(err.message ?: "Could not join group")
                                                }
                                            }
                                        },
                                        onLeaveGroup = { groupId ->
                                            chats = chats.filterNot { it.id == groupId }
                                            if (KruzSupabaseClient.isSignedIn) {
                                                scope.launch { KruzSupabaseClient.leaveGroupChat(groupId) }
                                            }
                                            showToast("Left group")
                                        },
                                        onStartDmWithUser = { otherId, dName, dHandle, avUrl ->
                                            scope.launch {
                                                if (!KruzSupabaseClient.isSignedIn) {
                                                    showToast("Sign in to send messages")
                                                    return@launch
                                                }
                                                KruzSupabaseClient.startOrGetDm(otherId).onSuccess { convId ->
                                                    if (chats.none { it.id == convId }) {
                                                        chats = listOf(
                                                            ChatThreadItem(
                                                                id = convId,
                                                                type = "dm",
                                                                name = dName,
                                                                subtitle = "@$dHandle",
                                                                initials = dName.take(2).uppercase(),
                                                                accentHex = 0xFF2E323B,
                                                                avatarUrl = avUrl,
                                                                encrypted = true,
                                                                unread = 0,
                                                                lastTime = "now", lastActivityAtMs = System.currentTimeMillis(),
                                                            ),
                                                        ) + chats
                                                    }
                                                    showToast("Started chat with $dName")
                                                }.onFailure { err ->
                                                    showToast(err.message ?: "Could not start chat")
                                                }
                                            }
                                        },
                                        onMarkRead = { id ->
                                            if (chats.any { it.id == id && it.unread > 0 }) {
                                                chats = chats.map { if (it.id == id && it.unread > 0) it.copy(unread = 0) else it }
                                            }
                                            if (KruzSupabaseClient.isSignedIn) {
                                                scope.launch { KruzSupabaseClient.markConversationRead(id) }
                                            }
                                        },
                                        onMarkUnread = { id ->
                                            chats = chats.map { if (it.id == id) it.copy(unread = maxOf(it.unread, 1)) else it }
                                            if (KruzSupabaseClient.isSignedIn) {
                                                scope.launch { KruzSupabaseClient.markConversationUnread(id) }
                                            }
                                        },
                                        onDeleteThread = { id ->
                                            chats = chats.filterNot { it.id == id }
                                        },
                                        onOpenProfile = { handle ->
                                            if (handle.isNotBlank()) {
                                                profileHandle = handle
                                                profileInitialEdit = false
                                                profileInitialTab = 0
                                                profileInitialConnectionsTab = null
                                                showProfile = true
                                            }
                                        },
                                        onToggleReaction = { threadId, msgId, emoji, isServer, serverId, channelId ->
                                            fun toggleRx(m: ChatMessageItem): ChatMessageItem {
                                                if (m.id != msgId) return m
                                                val list = if (m.discordReactions.isNotEmpty()) m.discordReactions else m.reactions.map { ChatReactionItem(it, 1, true) }
                                                val existing = list.find { it.emoji == emoji }
                                                val next = if (existing != null) {
                                                    if (existing.reacted) {
                                                        if (existing.count <= 1) list.filterNot { it.emoji == emoji }
                                                        else list.map { if (it.emoji == emoji) it.copy(count = it.count - 1, reacted = false) else it }
                                                    } else {
                                                        list.map { if (it.emoji == emoji) it.copy(count = it.count + 1, reacted = true) else it }
                                                    }
                                                } else {
                                                    list + ChatReactionItem(emoji, 1, true)
                                                }
                                                return m.copy(discordReactions = next)
                                            }
                                            if (isServer && serverId != null && channelId != null) {
                                                discordServers = discordServers.map { srv ->
                                                    if (srv.id != serverId) srv
                                                    else srv.copy(channels = srv.channels.map { ch -> if (ch.id != channelId) ch else ch.copy(messages = ch.messages.map(::toggleRx)) })
                                                }
                                            } else {
                                                chats = chats.map { t -> if (t.id != threadId) t else t.copy(messages = t.messages.map(::toggleRx)) }
                                            }
                                        },
                                        onEditMessage = { threadId, msgId, newText, isServer, serverId, channelId ->
                                            fun editMsg(m: ChatMessageItem): ChatMessageItem =
                                                if (m.id == msgId) m.copy(text = newText, edited = true) else m
                                            if (isServer && serverId != null && channelId != null) {
                                                discordServers = discordServers.map { srv ->
                                                    if (srv.id != serverId) srv
                                                    else srv.copy(channels = srv.channels.map { ch -> if (ch.id != channelId) ch else ch.copy(messages = ch.messages.map(::editMsg)) })
                                                }
                                                showToast("Message edited")
                                            } else {
                                                val prevChats = chats
                                                chats = chats.map { t ->
                                                    if (t.id != threadId) t
                                                    else {
                                                        val updated = t.messages.map(::editMsg)
                                                        t.copy(messages = updated, subtitle = if (updated.lastOrNull()?.id == msgId) com.kruz.app.push.KruzNotificationHelper.sanitizeForInAppDisplay(newText) else t.subtitle)
                                                    }
                                                }
                                                if (KruzSupabaseClient.isSignedIn && Regex("^[0-9a-fA-F-]{36}$").matches(msgId)) {
                                                    scope.launch {
                                                        val res = KruzSupabaseClient.editChatMessage(msgId, newText)
                                                        if (res.isFailure) {
                                                            chats = prevChats
                                                            showToast(res.exceptionOrNull()?.message?.takeIf { it.isNotBlank() } ?: "Messages can only be edited within 15 minutes")
                                                        } else {
                                                            showToast("Message edited")
                                                        }
                                                    }
                                                } else {
                                                    showToast("Message edited")
                                                }
                                            }
                                        },
                                        onUnsendMessage = { threadId, msgId, isServer, serverId, channelId ->
                                            fun unsendMsg(m: ChatMessageItem): ChatMessageItem =
                                                if (m.id == msgId) m.copy(text = "", unsent = true, discordReactions = emptyList(), reactions = emptyList()) else m
                                            if (isServer && serverId != null && channelId != null) {
                                                discordServers = discordServers.map { srv ->
                                                    if (srv.id != serverId) srv
                                                    else srv.copy(channels = srv.channels.map { ch -> if (ch.id != channelId) ch else ch.copy(messages = ch.messages.map(::unsendMsg)) })
                                                }
                                            } else {
                                                chats = chats.map { t ->
                                                    if (t.id != threadId) t
                                                    else {
                                                        val updated = t.messages.map(::unsendMsg)
                                                        t.copy(messages = updated, subtitle = if (updated.lastOrNull()?.id == msgId) "Message unsent" else t.subtitle)
                                                    }
                                                }
                                                if (KruzSupabaseClient.isSignedIn) {
                                                    scope.launch { KruzSupabaseClient.unsendMessage(msgId) }
                                                }
                                            }
                                            showToast("Message unsent")
                                        },
                                        onSendMessage = { id, text, replyTo, linkPreview ->
                                            val newMsgId = "m-${System.currentTimeMillis()}"
                                            val nowIso = utcNowIso()
                                            val isOnline = chats.find { it.id == id }?.online == true
                                            chats = chats.map { t ->
                                                if (t.id == id) {
                                                    t.copy(
                                                        subtitle = com.kruz.app.push.KruzNotificationHelper.sanitizeForInAppDisplay(text),
                                                        lastTime = "now", lastActivityAtMs = System.currentTimeMillis(),
                                                        messages = t.messages + ChatMessageItem(
                                                            id = newMsgId,
                                                            sender = "me",
                                                            senderName = userName,
                                                            senderVerified = subscriptionTier != SubscriptionTier.FREE,
                                                            senderIsOrg = subscriptionTier.isOrg,
                                                            senderIsGov = subscriptionTier.isGov,
                                                            senderAffiliatedOrg = userAffiliatedOrg,
                                                            senderAffiliatedOrgAvatarUrl = userAffiliatedOrgAvatarUrl,
                                                            text = text,
                                                            linkPreview = linkPreview,
                                                            time = "now",
                                                            replyTo = replyTo,
                                                            status = "sent",
                                                            createdAtIso = nowIso,
                                                        ),
                                                    )
                                                } else t
                                            }
                                            if (KruzSupabaseClient.isSignedIn) {
                                                val peerUid = chats.find { it.id == id }?.peerUserId
                                                scope.launch {
                                                    val targetConvId = if (id.length == 36) id
                                                    else peerUid?.takeIf { it.length == 36 }?.let { KruzSupabaseClient.startOrGetDm(it).getOrNull()?.takeIf { r -> r.length == 36 } }
                                                    if (targetConvId == null) {
                                                        chats = chats.map { t ->
                                                            if (t.id != id) t
                                                            else t.copy(messages = t.messages.filterNot { m -> m.id == newMsgId })
                                                        }
                                                        showToast("Message could not be sent. Please try again.")
                                                        return@launch
                                                    }
                                                    KruzSupabaseClient.sendMessageDetailed(
                                                        conversationId = targetConvId,
                                                        body = text,
                                                        replyToId = replyTo?.messageId?.takeIf { it.isNotBlank() },
                                                        linkPreviewJson = linkPreview?.toJsonObject(),
                                                    ).onSuccess { inserted ->
                                                        val realId = inserted.optString("id").takeIf { it.isNotBlank() }
                                                        val realCreatedAt = inserted.optString("created_at").takeIf { it.isNotBlank() } ?: nowIso
                                                        if (realId != null) {
                                                            chats = chats.map { t ->
                                                                if (t.id != id && t.id != targetConvId) t
                                                                else {
                                                                    val nextMsgs = if (t.messages.any { m -> m.id == realId }) {
                                                                        t.messages.filterNot { m -> m.id == newMsgId }
                                                                    } else {
                                                                        t.messages.map { m ->
                                                                            if (m.id == newMsgId) m.copy(id = realId, createdAtIso = realCreatedAt) else m
                                                                        }
                                                                    }
                                                                    t.copy(id = targetConvId, messages = nextMsgs)
                                                                }
                                                            }
                                                        }
                                                    }.onFailure { err ->
                                                        chats = chats.map { t ->
                                                            if (t.id != id && t.id != targetConvId) t
                                                            else t.copy(messages = t.messages.filterNot { m -> m.id == newMsgId })
                                                        }
                                                        val rawErr = err.message.orEmpty()
                                                        val cleanMsg = when {
                                                            rawErr.contains("group_slow_mode") -> rawErr.replace(Regex("^.*group_slow_mode:\\s*", RegexOption.IGNORE_CASE), "")
                                                            rawErr.contains("square_slow_mode") -> rawErr.replace(Regex("^.*square_slow_mode:\\s*", RegexOption.IGNORE_CASE), "")
                                                            rawErr.contains("square_muted") -> "You are currently timed out in The Square."
                                                            rawErr.contains("square_read_only") -> "The Square is currently read-only."
                                                            rawErr.contains("square_banned") -> "You have been removed from The Square."
                                                            else -> "Message could not be sent. Please try again."
                                                        }
                                                        showToast(cleanMsg)
                                                    }
                                                }
                                            } else if (isOnline) {
                                                scope.launch {
                                                    delay(850)
                                                    chats = chats.map { t ->
                                                        if (t.id != id) t
                                                        else t.copy(messages = t.messages.map { m -> if (m.id == newMsgId && !m.unsent) m.copy(status = "delivered") else m })
                                                    }
                                                    delay(1750)
                                                    chats = chats.map { t ->
                                                        if (t.id != id) t
                                                        else t.copy(messages = t.messages.map { m -> if (m.id == newMsgId && !m.unsent) m.copy(status = "seen") else m })
                                                    }
                                                }
                                            }
                                        },
                                        onSendServerMessage = { serverId, channelId, text, replyTo ->
                                            discordServers = discordServers.map { srv ->
                                                if (srv.id != serverId) srv
                                                else srv.copy(
                                                    channels = srv.channels.map { ch ->
                                                        if (ch.id != channelId) ch
                                                        else ch.copy(
                                                            messages = ch.messages + ChatMessageItem(
                                                                id = "sm-${System.currentTimeMillis()}",
                                                                sender = "me",
                                                                senderName = userName,
                                                                text = text,
                                                                time = "now",
                                                                replyTo = replyTo,
                                                            ),
                                                        )
                                                    },
                                                )
                                            }
                                        },
                                        onJoinServer = { srv ->
                                            if (discordServers.none { it.id == srv.id }) {
                                                discordServers = discordServers + srv
                                            }
                                        },
                                        onStartDirectCall = { peerHandle, peerName, mode ->
                                            if (!KruzSupabaseClient.isSignedIn) {
                                                showToast("Sign in to make calls")
                                            } else {
                                                scope.launch {
                                                    val prof = KruzSupabaseClient.fetchProfileByHandle(peerHandle)
                                                    val peerId = KruzSupabaseClient.optClean(prof, "id")
                                                    if (peerId.isNullOrBlank()) {
                                                        showToast("Could not reach @$peerHandle")
                                                        return@launch
                                                    }
                                                    KruzSupabaseClient.createCall(mode, peerName, listOf(peerId), null)
                                                        .onSuccess { res ->
                                                            val cid = res.optString("id")
                                                            val updated = parseCallRecords(KruzSupabaseClient.listMyCalls())
                                                            myCalls = updated
                                                            activeCall = updated.find { it.id == cid }
                                                                ?: KruzCallRecord(
                                                                    id = cid,
                                                                    hostId = KruzSupabaseClient.currentUserId.orEmpty(),
                                                                    callType = mode,
                                                                    mode = "direct",
                                                                    title = peerName,
                                                                    status = "ringing",
                                                                    inviteCode = res.optString("invite_code"),
                                                                    scheduledFor = null,
                                                                    myStatus = "joined",
                                                                    participants = emptyList(),
                                                                )
                                                        }.onFailure { err ->
                                                            showToast(KruzSupabaseClient.toFriendlyErrorMessage(err, "Could not start call"))
                                                        }
                                                }
                                            }
                                        },
                                        onStartGroupCall = { thread, mode ->
                                            if (!KruzSupabaseClient.isSignedIn) {
                                                showToast("Sign in to make calls")
                                            } else {
                                                scope.launch {
                                                    KruzSupabaseClient.createCall(
                                                        callType = mode,
                                                        title = thread.name,
                                                        inviteeIds = emptyList(),
                                                        scheduledForIso = null,
                                                        conversationId = thread.id,
                                                    ).onSuccess { res ->
                                                        val cid = res.optString("id")
                                                        val updated = parseCallRecords(KruzSupabaseClient.listMyCalls())
                                                        myCalls = updated
                                                        val created = updated.find { it.id == cid }
                                                            ?: KruzCallRecord(
                                                                id = cid,
                                                                hostId = KruzSupabaseClient.currentUserId.orEmpty(),
                                                                callType = mode,
                                                                mode = "group",
                                                                title = thread.name,
                                                                status = "ringing",
                                                                inviteCode = res.optString("invite_code"),
                                                                scheduledFor = null,
                                                                myStatus = "joined",
                                                                participants = emptyList(),
                                                                groupName = thread.name,
                                                                groupAvatarUrl = thread.avatarUrl,
                                                                conversationId = thread.id,
                                                            )
                                                        activeCall = created
                                                    }.onFailure { err ->
                                                        showToast(KruzSupabaseClient.toFriendlyErrorMessage(err, "Could not start group call"))
                                                    }
                                                }
                                            }
                                        },
                                        onToggleMuteThread = { threadId, muted, snoozeHours ->
                                            chats = chats.map { if (it.id == threadId) it.copy(muted = muted) else it }
                                            if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                                scope.launch {
                                                    KruzSupabaseClient.setConversationMuted(threadId, muted, snoozeHours)
                                                }
                                            }
                                        },
                                        onThreadOpenChange = { chatRoomOpen = it },
                                        onEditorOpenChange = { groupEditorOpen = it },
                                        onToast = ::showToast,
                                    )
                                }
                            }

                            if (!floatElseBottomBar) {
                                renderBottomChrome(null)
                            }
                        }
                        if (floatElseBottomBar) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.BottomCenter)
                                    .onSizeChanged { if (it.height > 0) bottomBarHeightPx = it.height.toFloat() },
                            ) {
                                renderBottomChrome(chromeHazeState)
                            }
                        }
                        }
                    }

                    // Single persistent WebRTC & recording bridge kept alive across minimize/expand
                    activeSpace?.let { liveSp ->
                        val isHostNow = liveSp.hostId.isNotBlank() && liveSp.hostId == KruzSupabaseClient.currentUserId
                        val isUuidNow = Regex("^[0-9a-fA-F-]{36}$").matches(liveSp.id)
                        val effectiveStage = isHostNow || spaceRoleIsStage
                        LaunchedEffect(liveSp.id) {
                            spaceSelfMuted = !isHostNow
                            spaceRoleIsStage = isHostNow
                            spaceIsRecording = false
                            spaceRtcConnected = false
                            spaceRtcSpeakingIds = emptySet()
                            spaceEndRecordingNonce = 0
                            spaceIsSavingReplay = false
                        }
                        if (isUuidNow && !isRobolectric && KruzSupabaseClient.isSignedIn && (!effectiveStage || spaceMicPermGranted)) {
                            com.kruz.app.ui.components.KruzRtcBridge(
                                roomKey = "space:${liveSp.id}",
                                mode = "space",
                                role = if (effectiveStage) "speaker" else "listener",
                                displayName = userName.ifBlank { liveSp.hostName.ifBlank { "Listener" } },
                                muted = spaceSelfMuted,
                                camOn = false,
                                speakerOn = true,
                                showVideoSurface = false,
                                recordEnabled = isHostNow && liveSp.recordSpace,
                                spaceId = liveSp.id,
                                stopAndUploadNonce = spaceEndRecordingNonce,
                                onConnectionChange = { connected, _, _ ->
                                    spaceRtcConnected = connected
                                },
                                onSpeakingPeersChange = { ids -> spaceRtcSpeakingIds = ids },
                                onRecordingStateChange = { rec, _ -> spaceIsRecording = rec },
                                onRecordingFinished = { audioUrl, durSec ->
                                    spaceEndFallbackJob?.cancel()
                                    spaceEndFallbackJob = null
                                    scope.launch {
                                        if (!audioUrl.isNullOrBlank() && isUuidNow) {
                                            KruzSupabaseClient.saveSpaceRecording(liveSp.id, audioUrl, durSec.takeIf { it > 0 })
                                            updateSpaceAcrossState(liveSp.id) {
                                                it.copy(audioUrl = audioUrl, durationSec = durSec.takeIf { d -> d > 0 } ?: it.durationSec)
                                            }
                                            showToast("Space replay saved")
                                        } else if (spaceIsSavingReplay) {
                                            showToast("Space ended · No audio was captured")
                                        }
                                        handleEndSpace(liveSp)
                                    }
                                },
                                modifier = Modifier.size(1.dp).alpha(0.01f),
                            )
                        }
                    }

                    if (activeSpace != null && spaceExpanded) {
                        KruzOverlayContainer {
                        SpaceMiniPlayer(
                            space = activeSpace!!,
                            expanded = true,
                            isHost = activeSpace?.hostId?.isNotBlank() == true && activeSpace?.hostId == KruzSupabaseClient.currentUserId,
                            onExpandedChange = { spaceExpanded = it },
                            onLeave = handleLeaveSpace,
                            onEndSpace = triggerEndActiveSpace,
                            onRecordingSaved = { sid, audioUrl, durSec ->
                                updateSpaceAcrossState(sid) {
                                    it.copy(audioUrl = audioUrl, durationSec = durSec.takeIf { d -> d > 0 } ?: it.durationSec)
                                }
                            },
                            externalRtcConnected = spaceRtcConnected,
                            externalRtcSpeakingIds = spaceRtcSpeakingIds,
                            externalIsRecordingAudio = spaceIsRecording,
                            externalIsSavingReplay = spaceIsSavingReplay,
                            onSelfMutedChange = { spaceSelfMuted = it },
                            onStageRoleChange = { spaceRoleIsStage = it },
                            onMicPermissionChange = { spaceMicPermGranted = it },
                            manageRtcExternally = true,
                            onOpenProfile = { h ->
                                spaceExpanded = false
                                profileHandle = h.trim().removePrefix("@")
                                showProfile = true
                            },
                            onToast = ::showToast,
                        )
                        }
                    }

                    KruzSpaceReplaySheet(
                        onOpenHost = { h ->
                            com.kruz.app.media.KruzSpaceReplayEngine.minimize()
                            profileHandle = h
                            profileInitialTab = 0
                            profileInitialConnectionsTab = null
                            showProfile = true
                        },
                        onShareSpace = { sp ->
                            com.kruz.app.util.KruzShareHelper.shareLink(
                                ctx,
                                sp.title,
                                "Listen to ${sp.hostName}'s Space replay on Kruz",
                                com.kruz.app.util.KruzShareHelper.postUrl(sp.postId ?: sp.id),
                            )
                        },
                    )

                    if (showProfile) {
                        KruzOverlayContainer {
                        val viewingSelf = profileHandle.isBlank() || (selfHandle.isNotBlank() && profileHandle.equals(selfHandle, ignoreCase = true))
                        val authorSample = posts.firstOrNull { it.handle.equals(profileHandle, ignoreCase = true) }
                        val chatPeerSample = chats.firstOrNull {
                            it.name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_') == profileHandle.lowercase()
                        }
                        val vibePeerSample = vibePeers.firstOrNull {
                            it.name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_') == profileHandle.lowercase()
                        }
                        ProfileScreen(
                            campus = if (viewingSelf) campus else (authorSample?.campus ?: vibePeerSample?.campus ?: ""),
                            posts = posts.filter { it.handle.equals(profileHandle, ignoreCase = true) },
                            savedPosts = posts.filter { it.bookmarked },
                            repostedReelNotes = repostedReelNotes,
                            userName = if (viewingSelf) userName else (authorSample?.authorName ?: chatPeerSample?.name ?: vibePeerSample?.name ?: profileHandle),
                            handle = if (viewingSelf && selfHandle.isNotBlank()) selfHandle else profileHandle,
                            currentUserHandle = selfHandle,
                            isSelf = viewingSelf,
                            onOpenPostAnalytics = { postId -> activePostAnalyticsId = postId },
                            userBio = if (viewingSelf) userBio else (vibePeerSample?.let { "${it.course} ${it.level} · ${it.interest}" } ?: ""),
                            userDept = if (viewingSelf) userDept else "",
                            userLevel = if (viewingSelf) userLevel else "",
                            userLocation = if (viewingSelf) userLocation else "",
                            userWebsite = if (viewingSelf) userWebsite else "",
                            userBannerRes = if (viewingSelf) userBannerRes else null,
                            userAvatarRes = if (viewingSelf) userAvatarRes else (authorSample?.avatarRes ?: chatPeerSample?.avatarRes ?: vibePeerSample?.avatarRes),
                            isSquareAvatar = if (viewingSelf) isSquareAvatar else (authorSample?.isSquareAvatar ?: chatPeerSample?.isSquareAvatar ?: false),
                            onPickAvatarUri = { userAvatarUri = it },
                            onPickAvatarCropped = { bmp, bytes ->
                                userAvatarCropped = bmp
                                if (KruzSupabaseClient.isSignedIn) {
                                    scope.launch {
                                        val url = KruzSupabaseClient.uploadMedia("avatars", "avatar.jpg", bytes)
                                        if (url != null) {
                                            userAvatarUrl = url
                                            propagateSelfProfile(nextAvatarUrl = url)
                                            KruzSupabaseClient.updateProfile(org.json.JSONObject().put("avatar_url", url))
                                        }
                                    }
                                }
                            },
                            onPickBannerCropped = { bmp, bytes ->
                                userBannerCropped = bmp
                                if (KruzSupabaseClient.isSignedIn) {
                                    scope.launch {
                                        val url = KruzSupabaseClient.uploadMedia("banners", "banner.jpg", bytes)
                                        if (url != null) {
                                            userBannerUrl = url
                                            propagateSelfProfile(nextBannerUrl = url)
                                            KruzSupabaseClient.updateProfile(org.json.JSONObject().put("banner_url", url))
                                        }
                                    }
                                }
                            },
                            allPosts = posts,
                            squads = threads,
                            communities = communities,
                            reels = reels,
                            marketAssets = marketAssets,
                            kzBalance = kzBalance,
                            pinnedPostId = pinnedPostId,
                            onOpenSquad = { sqId ->
                                showProfile = false
                                activeTab = KruzTab.SQUADS
                                openSquadPostId = sqId
                            },
                            onOpenReels = {
                                showProfile = false
                                activeTab = KruzTab.REELS
                            },
                            onOpenReel = { _ ->
                                showProfile = false
                                activeTab = KruzTab.REELS
                            },
                            onOpenProfile = { targetHandle ->
                                profileHandle = targetHandle
                                profileInitialTab = 0
                                profileInitialEdit = false
                                profileInitialConnectionsTab = null
                                showProfile = true
                            },
                            onSearchHashtag = { tag ->
                                showProfile = false
                                searchInitialQuery = tag
                                searchInitialTab = 1
                                showSearch = true
                            },
                            onOpenCommunity = { slug ->
                                showProfile = false
                                val norm = if (slug.startsWith("k/", ignoreCase = true)) slug else "k/$slug"
                                selectedSquadCommunity = norm
                                openCommunityPageSlug = norm
                                activeTab = KruzTab.SQUADS
                            },
                            onFollowChanged = { nowFollowing, _, selfFollowing ->
                                followingCount = if (selfFollowing >= 0) selfFollowing else (followingCount + if (nowFollowing) 1 else -1).coerceAtLeast(0)
                            },
                            onJoinLiveSpace = { sid, title, topic, spCampus, listeners ->
                                showProfile = false
                                val existing = spaces.firstOrNull { it.id == sid }
                                handleJoinSpace(
                                    existing ?: SpaceItem(
                                        id = sid,
                                        title = title,
                                        campus = spCampus.ifBlank { campus },
                                        topic = topic.ifBlank { "Live Space" },
                                        listeners = maxOf(1, listeners),
                                        status = "live",
                                    ),
                                )
                            },
                            subscriptionTier = if (viewingSelf) subscriptionTier else if (authorSample?.isGov == true || chatPeerSample?.isGov == true) SubscriptionTier.GOV_SCHOOL else if (authorSample?.isSquareAvatar == true || chatPeerSample?.isSquareAvatar == true) SubscriptionTier.ORG_STARTER else SubscriptionTier.FREE,
                            affiliatedOrg = if (viewingSelf) userAffiliatedOrg else (authorSample?.affiliatedOrg ?: chatPeerSample?.affiliatedOrg ?: vibePeerSample?.affiliatedOrg),
                            affiliatedOrgAvatarUrl = if (viewingSelf) userAffiliatedOrgAvatarUrl else (authorSample?.affiliatedOrgAvatarUrl ?: chatPeerSample?.affiliatedOrgAvatarUrl ?: vibePeerSample?.affiliatedOrgAvatarUrl),
                            followingCount = if (viewingSelf) followingCount else 0,
                            followersCount = if (viewingSelf) followersCount else 0,
                            karmaCount = if (viewingSelf) karmaCount else 0,
                            userAvatarUrl = if (viewingSelf) userAvatarUrl else authorSample?.avatarUrl,
                            userBannerUrl = if (viewingSelf) userBannerUrl else null,
                            joinedDate = if (viewingSelf) userJoinedDate else "",
                            verifiedSince = if (viewingSelf) userVerifiedSince else "",
                            initialTab = profileInitialTab,
                            initialEditOpen = profileInitialEdit && viewingSelf,
                            isLoading = isHydratingFeed,
                            initialVerifiedSheetOpen = profileInitialVerifiedSheet || initialPreviewRoute == "verified_sheet",
                            initialAboutOpen = initialPreviewRoute == "about_account",
                            initialConnectionsTab = profileInitialConnectionsTab ?: if (initialPreviewRoute == "connections") "Followers" else null,
                            onOpenPremium = { profileInitialVerifiedSheet = false; showProfile = false; activeSheet = "premium" },
                            onOpenAchievements = { h, slug ->
                                val cleanHandle = h.trim().removePrefix("@").ifBlank { selfHandle }
                                achievementsHandle = cleanHandle
                                achievementsInitialSlug = slug
                                achievementsIsOwner = selfHandle.isNotBlank() && cleanHandle.equals(selfHandle, ignoreCase = true)
                                showAchievements = true
                            },
                            onOpenMonetization = { showProfile = false; activeSheet = "creator_studio" },
                            onOpenTip = { cid, h -> tipTarget = cid to h },
                            onOpenSubscribe = { cid, h, plan -> subTarget = Triple(cid, h, plan) },
                            ownerModeration = if (viewingSelf) ownerModeration else null,
                            onOpenAppeal = { showAppealSheet = true },
                            onOpenMarketAsset = { id -> openMarketAssetId = id },
                            bottomNavBar = if (isCompact && !imeOpen) {
                                {
                                    BottomTabBar(
                                        activeTab = activeTab,
                                        unreadMessages = chats.sumOf { it.unread },
                                        onSelectTab = {
                                            profileInitialEdit = false
                                            profileInitialConnectionsTab = null
                                            showProfile = false
                                            openPulsePostId = null
                                            openSquadPostId = null
                                            openCommunityPageSlug = null
                                            if (it != KruzTab.CHAT) chatRoomOpen = false
                                            activeTab = it
                                        },
                                    )
                                }
                            } else null,
                            onUpdateProfile = { name, bio, nextCampus, dept, level, location, website, bannerRes, avatarRes, sq ->
                                val effectiveSq = sq && subscriptionTier.isOrg
                                val prevCampus = campus
                                userName = name
                                userBio = bio
                                campus = nextCampus
                                userDept = dept
                                userLevel = level
                                userLocation = location
                                userWebsite = website
                                userBannerRes = bannerRes
                                userAvatarRes = avatarRes
                                isSquareAvatar = effectiveSq
                                propagateSelfProfile(
                                    nextName = name,
                                    nextCampus = nextCampus,
                                    nextBio = bio,
                                    nextSquare = effectiveSq,
                                )
                                if (KruzSupabaseClient.isSignedIn) {
                                    scope.launch {
                                        val patch = org.json.JSONObject()
                                            .put("display_name", name.take(50))
                                            .put("bio", bio.take(160))
                                            .put("campus", nextCampus)
                                            .put("department", dept)
                                            .put("academic_level", level)
                                            .put("location", location)
                                            .put("website", website)
                                            .put("avatar_shape", if (effectiveSq) "square" else "circle")
                                        val ok = KruzSupabaseClient.updateProfile(patch)
                                        if (!ok) {
                                            campus = prevCampus
                                            propagateSelfProfile(nextCampus = prevCampus)
                                            showToast("Could not update profile (school: 1x/14d, username: 2x/14d)")
                                        }
                                    }
                                }
                                showToast("Profile updated")
                            },
                            onUpdateHandle = { nextHandle ->
                                val oldHandle = selfHandle
                                selfHandle = nextHandle
                                profileHandle = nextHandle
                                propagateSelfProfile(matchHandle = oldHandle, nextHandle = nextHandle)
                                if (KruzSupabaseClient.isSignedIn) {
                                    scope.launch {
                                        val ok = KruzSupabaseClient.updateProfile(org.json.JSONObject().put("handle", nextHandle))
                                        if (!ok) {
                                            selfHandle = oldHandle
                                            profileHandle = oldHandle
                                            propagateSelfProfile(matchHandle = nextHandle, nextHandle = oldHandle)
                                            showToast("Username could not be changed")
                                        }
                                    }
                                }
                            },
                            onOpenPost = { id ->
                                showProfile = false
                                openPulseCommentId = null
                                openPulsePostId = id
                                activeTab = KruzTab.PULSE
                            },
                            onOpenQuotedPost = openQuotedPostTarget,
                            onOpenCommentTarget = { postId, commentId, postKind, commSlug ->
                                openContentTarget(postId, commentId, postKind, commSlug)
                            },
                            onToggleLike = { id ->
                                val nowLiked = findPulseOrThreadChild(posts, id)?.liked != true
                                posts = updatePulseOrThreadChild(posts, id) { it.copy(liked = nowLiked, likes = (it.likes + if (nowLiked) 1 else -1).coerceAtLeast(0)) }
                                if (KruzSupabaseClient.isSignedIn) {
                                    scope.launch { KruzSupabaseClient.togglePostEngagement(id, "like", nowLiked) }
                                }
                            },
                            onToggleRepost = { id ->
                                val nowReposted = findPulseOrThreadChild(posts, id)?.reposted != true
                                posts = updatePulseOrThreadChild(posts, id) { it.copy(reposted = nowReposted, reposts = (it.reposts + if (nowReposted) 1 else -1).coerceAtLeast(0)) }
                                if (KruzSupabaseClient.isSignedIn) {
                                    scope.launch { KruzSupabaseClient.togglePostEngagement(id, "repost", nowReposted) }
                                }
                            },
                            onToggleBookmark = { id ->
                                val was = findPulseOrThreadChild(posts, id)?.bookmarked == true
                                val nowSaved = !was
                                posts = updatePulseOrThreadChild(posts, id) { it.copy(bookmarked = nowSaved) }
                                if (KruzSupabaseClient.isSignedIn) {
                                    scope.launch { KruzSupabaseClient.togglePostEngagement(id, "bookmark", nowSaved) }
                                }
                                showToast(if (was) "Removed from Bookmarks" else "Added to Bookmarks")
                            },
                            onTogglePinPost = { id ->
                                val nextPin = if (pinnedPostId == id) null else id
                                pinnedPostId = nextPin
                                if (KruzSupabaseClient.isSignedIn) {
                                    scope.launch { KruzSupabaseClient.setPinnedPost(nextPin) }
                                }
                            },
                            onDeletePost = deletePostEverywhere,
                            onVotePoll = votePollPulse,
                            onOpenPostMarket = ::openMarketForPulsePost,
                            onOpenRepostMenu = { post -> repostSheetPulse = post },
                            onOpenShareSheet = { post -> shareSheetPulseId = post.id },
                            onVoteSquad = voteSquad,
                            onToggleJoinSquad = toggleJoinSquad,
                            onToggleBookmarkSquad = toggleBookmarkSquad,
                            onDeleteSquad = deletePostEverywhere,
                            onOpenSquadMarket = ::openMarketForSquadThread,
                            onOpenSquadRepostMenu = { sq -> repostSheetSquad = sq },
                            onOpenSquadShareSheet = { sq -> shareSheetSquadId = sq.id },
                            onUncrosspostSquad = ::handleUncrosspostSquad,
                            onMessageUser = {
                                val targetHandle = profileHandle
                                showProfile = false
                                if (KruzSupabaseClient.isSignedIn && targetHandle.isNotBlank() && !targetHandle.equals(selfHandle, ignoreCase = true)) {
                                    scope.launch {
                                        val peer = KruzSupabaseClient.fetchProfileByHandle(targetHandle)
                                        val peerId = peer?.let { KruzSupabaseClient.optClean(it, "id") }
                                        if (peerId.isNullOrBlank()) {
                                            activeTab = KruzTab.CHAT
                                            showToast("Could not find @$targetHandle")
                                            return@launch
                                        }
                                        val dmName = peer.let { KruzSupabaseClient.optClean(it, "display_name") ?: targetHandle }
                                        val dmAvatar = peer.let { KruzSupabaseClient.optClean(it, "avatar_url") }
                                        val dmAffil = peer.let { KruzSupabaseClient.optClean(it, "affiliated_org") }
                                        val dmAffilAvatar = peer.let { KruzSupabaseClient.optClean(it, "affiliated_org_avatar_url") }
                                        val dmTierRaw = peer.let { KruzSupabaseClient.optClean(it, "account_tier") } ?: "free"
                                        val dmTier = SubscriptionTier.values().firstOrNull { it.name.equals(dmTierRaw, ignoreCase = true) } ?: SubscriptionTier.FREE
                                        KruzSupabaseClient.startOrGetDm(peerId).onSuccess { convId ->
                                            if (chats.none { it.id == convId }) {
                                                chats = listOf(
                                                    ChatThreadItem(
                                                        id = convId,
                                                        type = "dm",
                                                        name = dmName,
                                                        subtitle = "@$targetHandle",
                                                        initials = dmName.take(2).uppercase().ifBlank { "DM" },
                                                        accentHex = 0xFF2E323B,
                                                        avatarUrl = dmAvatar,
                                                        peerUserId = peerId,
                                                        peerHandle = targetHandle,
                                                        verified = dmTier != SubscriptionTier.FREE,
                                                        isGov = dmTier.isGov,
                                                        isSquareAvatar = dmTier.isOrg && KruzSupabaseClient.optClean(peer, "avatar_shape") == "square",
                                                        affiliatedOrg = dmAffil,
                                                        affiliatedOrgAvatarUrl = dmAffilAvatar,
                                                        encrypted = true,
                                                        unread = 0,
                                                        lastTime = "now", lastActivityAtMs = System.currentTimeMillis(),
                                                    ),
                                                ) + chats
                                            }
                                            initialOpenChatThreadId = convId
                                            activeTab = KruzTab.CHAT
                                        }.onFailure { err ->
                                            activeTab = KruzTab.CHAT
                                            showToast(err.message ?: "Could not start chat")
                                        }
                                    }
                                } else {
                                    activeTab = KruzTab.CHAT
                                }
                            },
                            onToast = ::showToast,
                            onBack = { profileInitialEdit = false; profileInitialConnectionsTab = null; profileInitialVerifiedSheet = false; profileHandle = selfHandle; showProfile = false },
                        )
                        }
                    }

                    LaunchedEffect(showAchievements, achievementsHandle, achievementsRefreshNonce) {
                        if (!showAchievements || achievementsHandle.isBlank()) return@LaunchedEffect
                        if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                            KruzSupabaseClient.fetchProfileAchievements(achievementsHandle).onSuccess { obj ->
                                achievementsIsOwner = obj.optBoolean("is_owner", achievementsIsOwner)
                                achievementsItems = com.kruz.app.model.parseProfileAchievements(obj)
                            }
                        }
                    }
                    unavailablePostReason?.let { reason ->
                        KruzOverlayContainer {
                            com.kruz.app.ui.components.KruzDeletedPostScreen(
                                reason = reason,
                                onBack = { unavailablePostReason = null },
                                onGoHome = {
                                    unavailablePostReason = null
                                    openPulsePostId = null
                                    openSquadPostId = null
                                    openCommunityPageSlug = null
                                    openReelId = null
                                    activeTab = KruzTab.PULSE
                                },
                                onSearch = {
                                    unavailablePostReason = null
                                    showSearch = true
                                },
                            )
                        }
                    }
                    if (showAchievements) {
                        KruzOverlayContainer {
                            com.kruz.app.ui.screens.AchievementsScreen(
                                handle = achievementsHandle.ifBlank { selfHandle },
                                items = achievementsItems,
                                isOwner = achievementsIsOwner,
                                initialSlug = achievementsInitialSlug,
                                onTogglePin = { slug ->
                                    val target = achievementsItems.firstOrNull { it.slug == slug } ?: return@AchievementsScreen
                                    if (!target.unlocked) return@AchievementsScreen
                                    val pinnedCount = achievementsItems.count { it.isPinned }
                                    if (!target.isPinned && pinnedCount >= 4) {
                                        showToast("You can pin up to 4 achievements on your profile.")
                                        return@AchievementsScreen
                                    }
                                    val nextPin = !target.isPinned
                                    achievementsItems = achievementsItems.map {
                                        if (it.slug == slug) it.copy(isPinned = nextPin) else it
                                    }
                                    if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                        scope.launch {
                                            KruzSupabaseClient.togglePinAchievement(slug).onSuccess {
                                                KruzSupabaseClient.fetchAchievementsSummary(achievementsHandle).onSuccess { sumObj ->
                                                    com.kruz.app.data.KruzFastCache.putAchievementsSummary(achievementsHandle, sumObj)
                                                }
                                                achievementsRefreshNonce += 1
                                            }.onFailure { err ->
                                                achievementsItems = achievementsItems.map {
                                                    if (it.slug == slug) it.copy(isPinned = !nextPin) else it
                                                }
                                                showToast(err.message ?: "Could not update pinned medal")
                                            }
                                        }
                                    }
                                },
                                onShareBadge = { badge ->
                                    val shareUrl = "https://app.kruzsocial.xyz/u/${achievementsHandle.removePrefix("@")}/achievements/${badge.slug}"
                                    val shareText = if (badge.unlocked) {
                                        "Earned \"${badge.name}\" on Kruz! $shareUrl"
                                    } else {
                                        "Check out the \"${badge.name}\" achievement on Kruz: $shareUrl"
                                    }
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, shareText)
                                    }
                                    runCatching { ctx.startActivity(Intent.createChooser(send, "Share achievement")) }
                                },
                                onBack = { showAchievements = false },
                            )
                        }
                    }

                    val handleSaveDraft: (
                        String?, String, String?, String, String?, String?, String,
                        List<PostMediaItem>, List<ComposeThreadEntry>, String?, com.kruz.app.ui.components.KruzLinkPreview?, (PostDraftItem) -> Unit,
                    ) -> Unit = { draftId, kind, dTitle, dBody, slug, flair, replyPolicy, mediaItems, threadEntries, reminderIso, linkPreview, onSaved ->
                        val tempId = draftId ?: "draft-${System.currentTimeMillis()}"
                        val optimistic = PostDraftItem(
                            id = tempId,
                            kind = kind,
                            title = dTitle,
                            body = dBody,
                            communitySlug = slug,
                            flair = flair,
                            replyPolicy = PostDraftItem.normalizeDraftReplyPolicy(replyPolicy),
                            mediaUrls = mediaItems.mapNotNull { it.url },
                            threadItems = threadEntries.map { DraftThreadItemPayload(it.text, it.resolvedMedia.mapNotNull { m -> m.url }) },
                            linkPreview = linkPreview,
                            reminderAt = reminderIso,
                            reminderEnabled = !reminderIso.isNullOrBlank(),
                        )
                        savedDrafts = listOf(optimistic) + savedDrafts.filterNot { it.id == tempId || it.id == draftId }
                        if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                            scope.launch {
                                val uploadedUrls = mediaItems.mapNotNull { item ->
                                    val u = item.url ?: return@mapNotNull null
                                    if (u.startsWith("content://") || u.startsWith("file://") || u.startsWith("/")) {
                                        KruzSupabaseClient.uploadMediaUri(ctx, "posts", u, isVideo = item.isVideo, uploadLabel = "Saving draft media...") ?: u
                                    } else u
                                }
                                val payloadThreads = if (threadEntries.isNotEmpty()) {
                                    threadEntries.map { entry ->
                                        val urls = entry.resolvedMedia.mapNotNull { m ->
                                            val u = m.url ?: return@mapNotNull null
                                            if (u.startsWith("content://") || u.startsWith("file://") || u.startsWith("/")) {
                                                KruzSupabaseClient.uploadMediaUri(ctx, "posts", u, isVideo = m.isVideo, uploadLabel = "Saving draft media...") ?: u
                                            } else u
                                        }
                                        DraftThreadItemPayload(entry.text, urls)
                                    }
                                } else listOf(DraftThreadItemPayload(dBody, uploadedUrls))
                                KruzSupabaseClient.savePostDraft(
                                    draftId = draftId,
                                    kind = kind,
                                    title = dTitle,
                                    body = dBody,
                                    communitySlug = slug,
                                    flair = flair,
                                    replyPolicy = replyPolicy,
                                    mediaUrls = uploadedUrls,
                                    threadItems = payloadThreads,
                                    reminderAt = reminderIso,
                                    linkPreviewJson = linkPreview?.toJsonObject(),
                                ).onSuccess { saved ->
                                    savedDrafts = listOf(saved) + savedDrafts.filterNot { it.id == tempId || it.id == saved.id }
                                    com.kruz.app.push.KruzDraftReminderScheduler.scheduleReminder(ctx, saved)
                                    onSaved(saved)
                                }
                            }
                        } else {
                            com.kruz.app.push.KruzDraftReminderScheduler.scheduleReminder(ctx, optimistic)
                            onSaved(optimistic)
                        }
                    }

                    val handleDeleteDraft: (String) -> Unit = { draftId ->
                        savedDrafts = savedDrafts.filterNot { it.id == draftId }
                        com.kruz.app.push.KruzDraftReminderScheduler.cancelReminder(ctx, draftId)
                        if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                            scope.launch { KruzSupabaseClient.deletePostDraft(draftId) }
                        }
                    }

                    val handleToggleDraftReminder: (PostDraftItem, String?) -> Unit = { draft, nextReminderIso ->
                        val updated = draft.copy(reminderAt = nextReminderIso, reminderEnabled = !nextReminderIso.isNullOrBlank())
                        savedDrafts = savedDrafts.map { if (it.id == draft.id) updated else it }
                        if (nextReminderIso != null) {
                            com.kruz.app.push.KruzDraftReminderScheduler.scheduleReminder(ctx, updated)
                            showToast("Draft reminder scheduled")
                        } else {
                            com.kruz.app.push.KruzDraftReminderScheduler.cancelReminder(ctx, draft.id)
                            showToast("Draft reminder turned off")
                        }
                        if (!isRobolectric && KruzSupabaseClient.isSignedIn && Regex("^[0-9a-fA-F-]{36}$").matches(draft.id)) {
                            scope.launch {
                                KruzSupabaseClient.savePostDraft(
                                    draftId = draft.id,
                                    kind = draft.kind,
                                    title = draft.title,
                                    body = draft.body,
                                    communitySlug = draft.communitySlug,
                                    flair = draft.flair,
                                    replyPolicy = draft.replyPolicy,
                                    mediaUrls = draft.mediaUrls,
                                    threadItems = draft.threadItems,
                                    pollJson = draft.pollJson,
                                    reminderAt = nextReminderIso,
                                )
                            }
                        }
                    }

                    val handleSchedulePost: (
                        String, String?, String, String?, String?, String,
                        List<PostMediaItem>, List<ComposeThreadEntry>, String, String,
                    ) -> Unit = { kind, sTitle, sBody, slug, flair, replyPolicy, mediaItems, extraEntries, scheduledForIso, _ ->
                        val tempId = "sch-${System.currentTimeMillis()}"
                        val optimistic = ScheduledPostItem(
                            id = tempId,
                            kind = kind,
                            title = sTitle,
                            body = sBody,
                            communitySlug = slug,
                            flair = flair,
                            replyPolicy = PostDraftItem.normalizeDraftReplyPolicy(replyPolicy),
                            mediaUrls = mediaItems.mapNotNull { it.url },
                            scheduledFor = scheduledForIso,
                            status = "scheduled",
                        )
                        scheduledPosts = listOf(optimistic) + scheduledPosts
                        if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                            scope.launch {
                                suspend fun uploadScheduledMedia(items: List<PostMediaItem>): Pair<org.json.JSONArray, List<String>> {
                                    val arr = org.json.JSONArray()
                                    val urls = mutableListOf<String>()
                                    for (item in items) {
                                        val rawUrl = item.url ?: continue
                                        val finalUrl = if (rawUrl.startsWith("content://") || rawUrl.startsWith("file://") || rawUrl.startsWith("/")) {
                                            KruzSupabaseClient.uploadMediaUri(ctx, "posts", rawUrl, isVideo = item.isVideo, uploadLabel = "Uploading scheduled media...") ?: rawUrl
                                        } else rawUrl
                                        urls.add(finalUrl)
                                        arr.put(JSONObject().put("url", finalUrl).put("type", if (item.isVideo) "video" else "image"))
                                    }
                                    return arr to urls
                                }
                                val normPolicy = PostDraftItem.normalizeDraftReplyPolicy(replyPolicy)
                                val (uploadedArr, uploadedUrls) = uploadScheduledMedia(mediaItems)
                                val row = JSONObject()
                                    .put("author_id", KruzSupabaseClient.currentUserId)
                                    .put("kind", kind)
                                    .put("campus", campus)
                                    .put("body", sBody)
                                    .put("reply_policy", normPolicy)
                                    .put("media_json", uploadedArr)
                                    .put("status", "scheduled")
                                    .put("scheduled_for", scheduledForIso)
                                    .put("thread_position", 0)
                                if (!sTitle.isNullOrBlank()) row.put("title", sTitle)
                                if (!slug.isNullOrBlank()) row.put("community_slug", slug)
                                if (!flair.isNullOrBlank()) row.put("flair", flair)
                                val inserted = KruzSupabaseClient.insertRow("posts", row)
                                val realId = inserted?.optString("id")?.takeIf { it.isNotBlank() }
                                if (realId != null) {
                                    scheduledPosts = scheduledPosts.map {
                                        if (it.id != tempId) it else it.copy(id = realId, mediaUrls = uploadedUrls)
                                    }
                                    var prevId = realId
                                    extraEntries.forEachIndexed { idx, entry ->
                                        val (childArr, _) = uploadScheduledMedia(entry.resolvedMedia)
                                        val childRow = JSONObject()
                                            .put("author_id", KruzSupabaseClient.currentUserId)
                                            .put("kind", kind)
                                            .put("campus", campus)
                                            .put("body", entry.text)
                                            .put("reply_policy", normPolicy)
                                            .put("media_json", childArr)
                                            .put("status", "scheduled")
                                            .put("scheduled_for", scheduledForIso)
                                            .put("thread_root_id", realId)
                                            .put("parent_post_id", prevId)
                                            .put("thread_position", idx + 1)
                                        val childInserted = KruzSupabaseClient.insertRow("posts", childRow)
                                        val childRealId = childInserted?.optString("id")?.takeIf { it.isNotBlank() }
                                        if (childRealId != null) prevId = childRealId
                                    }
                                }
                            }
                        }
                    }

                    val handleReschedulePost: (String, String, String) -> Unit = { postId, newIso, whenLabel ->
                        scheduledPosts = scheduledPosts.map {
                            if (it.id == postId) it.copy(scheduledFor = newIso) else it
                        }
                        if (!isRobolectric && KruzSupabaseClient.isSignedIn && Regex("^[0-9a-fA-F-]{36}$").matches(postId)) {
                            scope.launch {
                                KruzSupabaseClient.updateOwnScheduledPost(postId = postId, scheduledForIso = newIso)
                                    .onFailure { showToast(it.message ?: "Could not reschedule post") }
                            }
                        }
                        showToast("Rescheduled for $whenLabel")
                    }

                    val handleUpdateScheduledPost: (
                        postId: String,
                        kind: String,
                        title: String?,
                        body: String,
                        communitySlug: String?,
                        flair: String?,
                        replyPolicy: String,
                        mediaItems: List<PostMediaItem>,
                        linkPreview: com.kruz.app.ui.components.KruzLinkPreview?,
                        clearLinkPreview: Boolean,
                        scheduledForIso: String,
                        whenLabel: String,
                        threadEntries: List<ComposeThreadEntry>?,
                    ) -> Unit = { postId, kind, sTitle, sBody, slug, flair, replyPolicy, mediaItems, linkPreview, clearLinkPreview, scheduledForIso, _, threadEntries ->
                        val normPolicy = PostDraftItem.normalizeDraftReplyPolicy(replyPolicy)
                        val optimisticThreads = threadEntries?.map {
                            DraftThreadItemPayload(body = it.text, mediaUrls = it.resolvedMedia.mapNotNull { m -> m.url })
                        }.orEmpty()
                        scheduledPosts = scheduledPosts.map {
                            if (it.id != postId) it else it.copy(
                                kind = kind,
                                title = sTitle,
                                body = sBody,
                                communitySlug = slug,
                                flair = flair,
                                replyPolicy = normPolicy,
                                mediaUrls = mediaItems.mapNotNull { m -> m.url },
                                mediaItems = mediaItems,
                                linkPreview = linkPreview,
                                scheduledFor = scheduledForIso,
                                threadItems = if (optimisticThreads.isNotEmpty()) optimisticThreads else it.threadItems,
                            )
                        }
                        if (!isRobolectric && KruzSupabaseClient.isSignedIn && Regex("^[0-9a-fA-F-]{36}$").matches(postId)) {
                            scope.launch {
                                val arr = org.json.JSONArray()
                                val uploadedUrls = mutableListOf<String>()
                                for (item in mediaItems) {
                                    val rawUrl = item.url ?: continue
                                    val finalUrl = if (rawUrl.startsWith("content://") || rawUrl.startsWith("file://") || rawUrl.startsWith("/")) {
                                        KruzSupabaseClient.uploadMediaUri(ctx, "posts", rawUrl, isVideo = item.isVideo, uploadLabel = "Uploading scheduled media...") ?: rawUrl
                                    } else rawUrl
                                    uploadedUrls.add(finalUrl)
                                    arr.put(JSONObject().put("url", finalUrl).put("type", if (item.isVideo) "video" else "image"))
                                }
                                val threadsJson = if (kind == "pulse" && !threadEntries.isNullOrEmpty()) {
                                    org.json.JSONArray().apply {
                                        threadEntries.forEach { entry ->
                                            val emArr = org.json.JSONArray()
                                            for (m in entry.resolvedMedia) {
                                                val rawU = m.url ?: continue
                                                val finU = if (rawU.startsWith("content://") || rawU.startsWith("file://") || rawU.startsWith("/")) {
                                                    KruzSupabaseClient.uploadMediaUri(ctx, "posts", rawU, isVideo = m.isVideo, uploadLabel = "Uploading scheduled media...") ?: rawU
                                                } else rawU
                                                emArr.put(JSONObject().put("url", finU).put("type", if (m.isVideo) "video" else "image"))
                                            }
                                            put(JSONObject().put("text", entry.text).put("media_items", emArr))
                                        }
                                    }
                                } else null
                                KruzSupabaseClient.updateOwnScheduledPost(
                                    postId = postId,
                                    body = sBody,
                                    title = sTitle,
                                    scheduledForIso = scheduledForIso,
                                    mediaJson = if (mediaItems.isNotEmpty()) arr else org.json.JSONArray(),
                                    replyPolicy = normPolicy,
                                    communitySlug = slug,
                                    flair = flair,
                                    linkPreviewJson = linkPreview?.toJsonObject(),
                                    clearLinkPreview = clearLinkPreview,
                                    threadItemsJson = threadsJson,
                                ).onSuccess {
                                    val reloaded = runCatching { KruzSupabaseClient.fetchMyScheduledPosts() }.getOrNull()
                                    if (reloaded != null) scheduledPosts = reloaded
                                    showToast("Scheduled post updated")
                                }.onFailure {
                                    showToast(it.message ?: "Could not update scheduled post")
                                }
                            }
                        } else {
                            showToast("Scheduled post updated")
                        }
                    }

                    val handlePublishScheduledNow: (String) -> Unit = { postId ->
                        scheduledPosts = scheduledPosts.filterNot { it.id == postId }
                        if (!isRobolectric && KruzSupabaseClient.isSignedIn && Regex("^[0-9a-fA-F-]{36}$").matches(postId)) {
                            scope.launch {
                                KruzSupabaseClient.publishScheduledPostNow(postId)
                                    .onSuccess {
                                        val reloaded = runCatching { KruzSupabaseClient.fetchMyScheduledPosts() }.getOrNull()
                                        if (reloaded != null) scheduledPosts = reloaded
                                        feedRefreshNonce += 1
                                        showToast("Published now")
                                    }
                                    .onFailure { showToast(it.message ?: "Could not publish scheduled post") }
                            }
                        } else {
                            showToast("Published now")
                        }
                    }

                    val handleDeleteScheduledPost: (String) -> Unit = { postId ->
                        scheduledPosts = scheduledPosts.filterNot { it.id == postId }
                        if (!isRobolectric && KruzSupabaseClient.isSignedIn && Regex("^[0-9a-fA-F-]{36}$").matches(postId)) {
                            scope.launch { KruzSupabaseClient.deleteRow("posts", "id=eq.$postId") }
                        }
                    }

                    val renderComposerAndStory: @Composable BoxScope.() -> Unit = {
                    if (showCompose) {
                        KruzOverlayContainer {
                        ComposeScreen(
                            campus = campus,
                            initialMode = composeInitialMode,
                            communities = communities,
                            initialMediaRes = previewData?.composeInitialMediaRes,
                            initialThreadDrafts = previewData?.composeInitialThreadDrafts,
                            quotedPost = quotedPostForCompose,
                            userHandle = selfHandle,
                            userAvatarRes = userAvatarRes,
                            draftConfig = ComposeDraftScheduleConfig(
                                savedDrafts = savedDrafts,
                                scheduledPosts = scheduledPosts,
                                initialDraft = composeInitialDraft,
                                initialScheduledPost = composeInitialScheduled,
                                initialShowDraftsSheet = composeInitialShowDraftsSheet,
                                userName = userName,
                                userAvatarUrl = userAvatarUrl,
                                userIsSquare = isSquareAvatar,
                                userVerified = subscriptionTier != SubscriptionTier.FREE,
                                userIsOrg = subscriptionTier.isOrg,
                                userIsGov = subscriptionTier.isGov,
                                userAffiliatedOrg = userAffiliatedOrg,
                                userAffiliatedOrgAvatarUrl = userAffiliatedOrgAvatarUrl,
                                onSaveDraft = handleSaveDraft,
                                onDeleteDraft = handleDeleteDraft,
                                onToggleDraftReminder = handleToggleDraftReminder,
                                onSchedulePost = handleSchedulePost,
                                onUpdateScheduledPost = handleUpdateScheduledPost,
                                onReschedulePost = handleReschedulePost,
                                onPublishScheduledNow = handlePublishScheduledNow,
                                onDeleteScheduledPost = handleDeleteScheduledPost,
                            ),
                            onOpenCreateSpace = { showCompose = false; showCreateSpace = true },
                            onCreatePulse = { body, mediaRes, pollOptions, extraEntries, quoteSnap, mediaItems, linkPreview ->
                                val selfInit = userName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).ifBlank { "K" }
                                val ts = System.currentTimeMillis()
                                val localId = "p-$ts"
                                val optimisticChildren = extraEntries.mapIndexed { idx, entry ->
                                    val childId = "p-thr-$ts-$idx"
                                    val parentId = if (idx == 0) localId else "p-thr-$ts-${idx - 1}"
                                    PulsePostItem(
                                        id = childId,
                                        authorName = userName.ifBlank { "You" },
                                        handle = selfHandle.ifBlank { "you" },
                                        campus = campus,
                                        initials = selfInit,
                                        accentHex = 0xFF2E323B,
                                        avatarRes = userAvatarRes,
                                        avatarUrl = userAvatarUrl,
                                        isSquareAvatar = isSquareAvatar,
                                        verified = subscriptionTier != SubscriptionTier.FREE,
                                        isGov = subscriptionTier.isGov,
                                        affiliatedOrg = userAffiliatedOrg,
                                        affiliatedOrgAvatarUrl = userAffiliatedOrgAvatarUrl,
                                        timeAgo = "now",
                                        timestampFull = "Just now",
                                        category = "for-you",
                                        body = entry.text,
                                        imageRes = entry.mediaRes,
                                        mediaItems = entry.resolvedMedia,
                                        views = 1,
                                        likes = 0,
                                        reposts = 0,
                                        parentPostId = parentId,
                                        threadRootId = localId,
                                        threadPosition = idx + 1,
                                    )
                                }
                                val builtPoll = if (pollOptions.size >= 2) {
                                    PollData(
                                        totalVotes = 0,
                                        endsIn = "24h left",
                                        options = pollOptions.mapIndexed { idx, lbl -> PollOptionData("opt-$idx", lbl, 0) },
                                    )
                                } else null
                                posts = listOf(
                                    PulsePostItem(
                                        id = localId,
                                        authorName = userName.ifBlank { "You" },
                                        handle = selfHandle.ifBlank { "you" },
                                        campus = campus,
                                        initials = selfInit,
                                        accentHex = 0xFF2E323B,
                                        avatarRes = userAvatarRes,
                                        avatarUrl = userAvatarUrl,
                                        isSquareAvatar = isSquareAvatar,
                                        verified = subscriptionTier != SubscriptionTier.FREE,
                                        isGov = subscriptionTier.isGov,
                                        affiliatedOrg = userAffiliatedOrg,
                                        affiliatedOrgAvatarUrl = userAffiliatedOrgAvatarUrl,
                                        timeAgo = "now",
                                        timestampFull = "Just now",
                                        category = "for-you",
                                        body = body,
                                        imageRes = mediaRes,
                                        mediaItems = mediaItems,
                                        linkPreview = linkPreview,
                                        poll = builtPoll,
                                        quotedPost = quoteSnap,
                                        views = 1,
                                        likes = 0,
                                        reposts = 0,
                                        replies = emptyList(),
                                        threadPosition = 0,
                                        threadChildren = optimisticChildren,
                                    ),
                                ) + posts
                                if (quoteSnap != null && !quoteSnap.isComment) {
                                    posts = posts.map { if (it.id == quoteSnap.id) it.copy(quotes = it.quotes + 1) else it }
                                }
                                if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                    scope.launch {
                                        suspend fun uploadMediaList(list: List<PostMediaItem>): Pair<org.json.JSONArray, List<PostMediaItem>> {
                                            val json = org.json.JSONArray()
                                            val uploaded = mutableListOf<PostMediaItem>()
                                            for (item in list) {
                                                val rawUrl = item.url
                                                val finalUrl = if (!rawUrl.isNullOrBlank() && (rawUrl.startsWith("content://") || rawUrl.startsWith("file://") || rawUrl.startsWith("/"))) {
                                                    KruzSupabaseClient.uploadMediaUri(ctx, "posts", rawUrl, isVideo = item.isVideo, uploadLabel = "Uploading post media...") ?: rawUrl
                                                } else rawUrl
                                                val thumbUrl = if (item.isVideo && !rawUrl.isNullOrBlank()) {
                                                    val thumbBytes = KruzSupabaseClient.extractVideoThumbnailJpeg(ctx, rawUrl)
                                                    if (thumbBytes != null && thumbBytes.isNotEmpty()) {
                                                        KruzSupabaseClient.uploadMedia("posts", "thumb_${System.currentTimeMillis()}.jpg", thumbBytes)
                                                    } else null
                                                } else null
                                                if (!finalUrl.isNullOrBlank()) {
                                                    val mObj = JSONObject()
                                                        .put("url", finalUrl)
                                                        .put("type", if (item.isVideo) "video" else "image")
                                                    if (!thumbUrl.isNullOrBlank()) mObj.put("thumbnail_url", thumbUrl)
                                                    json.put(mObj)
                                                    uploaded.add(item.copy(url = finalUrl, thumbnailUrl = thumbUrl ?: item.thumbnailUrl))
                                                }
                                            }
                                            return json to uploaded
                                        }
                                        val (uploadedMediaJson, uploadedMediaItems) = uploadMediaList(mediaItems)
                                        val row = JSONObject()
                                            .put("author_id", KruzSupabaseClient.currentUserId)
                                            .put("kind", "pulse")
                                            .put("campus", campus)
                                            .put("body", body)
                                            .put("media_json", uploadedMediaJson)
                                            .put("thread_position", 0)
                                        if (linkPreview != null) {
                                            row.put("link_preview_json", linkPreview.toJsonObject())
                                        }
                                        if (builtPoll != null) {
                                            val optsArr = org.json.JSONArray()
                                            builtPoll.options.forEach { o ->
                                                optsArr.put(JSONObject().put("id", o.id).put("label", o.label).put("votes", o.votes))
                                            }
                                            row.put(
                                                "poll_json",
                                                JSONObject()
                                                    .put("total_votes", builtPoll.totalVotes)
                                                    .put("ends_in", builtPoll.endsIn)
                                                    .put("options", optsArr),
                                            )
                                        }
                                        val uuidRe = Regex("^[0-9a-fA-F-]{36}$")
                                        if (quoteSnap != null && uuidRe.matches(quoteSnap.id)) {
                                            if (quoteSnap.isComment) {
                                                row.put("quoted_comment_id", quoteSnap.id)
                                            } else {
                                                row.put("quoted_post_id", quoteSnap.id)
                                            }
                                        }
                                        val inserted = KruzSupabaseClient.insertRow("posts", row)
                                        val realRootId = inserted?.optString("id")?.takeIf { it.isNotBlank() }
                                        if (realRootId != null || uploadedMediaItems.isNotEmpty()) {
                                            posts = posts.map { p ->
                                                if (p.id != localId) p
                                                else p.copy(
                                                    id = realRootId ?: p.id,
                                                    mediaItems = if (uploadedMediaItems.isNotEmpty()) uploadedMediaItems else p.mediaItems,
                                                    threadChildren = p.threadChildren.mapIndexed { ci, c ->
                                                        c.copy(
                                                            threadRootId = realRootId ?: c.threadRootId,
                                                            parentPostId = if (ci == 0) (realRootId ?: c.parentPostId) else c.parentPostId,
                                                        )
                                                    },
                                                )
                                            }
                                        }
                                        if (realRootId != null && extraEntries.isNotEmpty()) {
                                            var prevSavedId = realRootId
                                            for ((idx, entry) in extraEntries.withIndex()) {
                                                val tempChildId = optimisticChildren[idx].id
                                                val (childMediaJson, childUploaded) = uploadMediaList(entry.resolvedMedia)
                                                val childRow = JSONObject()
                                                    .put("author_id", KruzSupabaseClient.currentUserId)
                                                    .put("kind", "pulse")
                                                    .put("campus", campus)
                                                    .put("body", entry.text)
                                                    .put("media_json", childMediaJson)
                                                    .put("parent_post_id", prevSavedId)
                                                    .put("thread_root_id", realRootId)
                                                    .put("thread_position", idx + 1)
                                                val childInserted = KruzSupabaseClient.insertRow("posts", childRow)
                                                val realChildId = childInserted?.optString("id")?.takeIf { it.isNotBlank() }
                                                if (realChildId != null) {
                                                    val savedParent = prevSavedId
                                                    prevSavedId = realChildId
                                                    posts = posts.map { p ->
                                                        if (p.id != realRootId) p
                                                        else p.copy(
                                                            threadChildren = p.threadChildren.mapIndexed { ci, c ->
                                                                when {
                                                                    c.id == tempChildId -> c.copy(
                                                                        id = realChildId,
                                                                        parentPostId = savedParent,
                                                                        threadRootId = realRootId,
                                                                        mediaItems = if (childUploaded.isNotEmpty()) childUploaded else c.mediaItems,
                                                                    )
                                                                    ci == idx + 1 -> c.copy(parentPostId = realChildId)
                                                                    else -> c
                                                                }
                                                            },
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                quotedPostForCompose = null
                                activeTab = KruzTab.PULSE
                                showToast(
                                    when {
                                        extraEntries.isNotEmpty() -> "Thread posted (${extraEntries.size + 1} posts)"
                                        quoteSnap != null -> "Quote posted"
                                        else -> "Posted"
                                    },
                                )
                            },
                            onCreateReel = { caption, sound, isLivePk, videoUri ->
                                val localReelId = "rl-${System.currentTimeMillis()}"
                                val selfInit = userName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "K" }
                                reels = listOf(
                                    ReelCardItem(
                                        id = localReelId,
                                        creatorHandle = selfHandle.ifBlank { "you" },
                                        creatorName = userName.ifBlank { "You" },
                                        creatorInitials = selfInit,
                                        creatorColor = 0xFF2E323B,
                                        creatorAvatarRes = userAvatarRes,
                                        creatorAvatarUrl = userAvatarUrl,
                                        creatorVerified = subscriptionTier != SubscriptionTier.FREE,
                                        creatorIsOrg = subscriptionTier.isOrg,
                                        creatorIsGov = subscriptionTier.isGov,
                                        creatorIsSquare = isSquareAvatar,
                                        affiliatedOrg = userAffiliatedOrg,
                                        affiliatedOrgAvatarUrl = userAffiliatedOrgAvatarUrl,
                                        campus = campus,
                                        badge = if (isLivePk) "LIVE PK" else "NEW",
                                        caption = caption,
                                        soundTitle = sound,
                                        posterRes = null,
                                        posterUrl = videoUri,
                                        videoUrl = videoUri,
                                        backdropHex = 0xFF141418,
                                        likes = 0,
                                        shares = 0,
                                        isLivePk = isLivePk,
                                        commentCount = 0,
                                        timeAgo = "now",
                                        comments = emptyList(),
                                    ),
                                ) + reels
                                if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                    scope.launch {
                                        val finalVideoUrl = if (!videoUri.isNullOrBlank() && (videoUri.startsWith("content://") || videoUri.startsWith("file://"))) {
                                            KruzSupabaseClient.uploadMediaUri(ctx, "reels", videoUri, isVideo = true, uploadLabel = "Uploading reel...") ?: videoUri
                                        } else videoUri
                                        val thumbUrl = if (!videoUri.isNullOrBlank()) {
                                            val thumbBytes = KruzSupabaseClient.extractVideoThumbnailJpeg(ctx, videoUri)
                                            if (thumbBytes != null && thumbBytes.isNotEmpty()) {
                                                KruzSupabaseClient.uploadMedia("reels", "thumb_${System.currentTimeMillis()}.jpg", thumbBytes)
                                            } else null
                                        } else null
                                        val mArr = org.json.JSONArray()
                                        if (!finalVideoUrl.isNullOrBlank()) {
                                            val itemObj = JSONObject().put("url", finalVideoUrl).put("type", "video")
                                            if (!thumbUrl.isNullOrBlank()) itemObj.put("thumbnail_url", thumbUrl)
                                            mArr.put(itemObj)
                                        }
                                        val row = JSONObject()
                                            .put("author_id", KruzSupabaseClient.currentUserId)
                                            .put("kind", "reel")
                                            .put("campus", campus)
                                            .put("body", caption)
                                            .put("sound_title", sound)
                                            .put("is_live_pk", isLivePk)
                                            .put("media_json", mArr)
                                        val inserted = KruzSupabaseClient.insertRow("posts", row)
                                        val realId = inserted?.optString("id")?.takeIf { it.isNotBlank() }
                                        if (realId != null || finalVideoUrl != videoUri || !thumbUrl.isNullOrBlank()) {
                                            reels = reels.map { r ->
                                                if (r.id != localReelId) r
                                                else r.copy(
                                                    id = realId ?: r.id,
                                                    videoUrl = finalVideoUrl ?: r.videoUrl,
                                                    thumbnailUrl = thumbUrl ?: r.thumbnailUrl,
                                                    posterUrl = thumbUrl ?: finalVideoUrl ?: r.posterUrl,
                                                )
                                            }
                                        }
                                    }
                                }
                                activeTab = KruzTab.REELS
                                showToast("Reel published")
                            },
                            onCreateSquad = { title, body, mask, sqMedia, slug, flairName, flairId, linkPreview ->
                                val cleanSlug = slug.ifBlank { "k/general" }
                                val normSlug = if (cleanSlug.startsWith("k/", ignoreCase = true)) cleanSlug.lowercase() else "k/${cleanSlug.lowercase()}"
                                val commIcon = communities.firstOrNull { it.slug.lowercase() == normSlug || it.slug.equals(cleanSlug, ignoreCase = true) }?.avatarUrl
                                val cMono = cleanSlug.removePrefix("k/").take(2).uppercase().ifBlank { "KG" }
                                val localSqId = "sq-${System.currentTimeMillis()}"
                                val effectiveFlair = flairName?.trim()?.takeIf { it.isNotEmpty() } ?: if (mask) "Anonymous" else ""
                                threads = listOf(
                                    SquadThreadItem(
                                        id = localSqId,
                                        community = cleanSlug,
                                        communityMono = cMono,
                                        communityBg = 0xFF2C2C32,
                                        communityAvatarUrl = commIcon,
                                        author = if (mask) "Anonymous" else selfHandle.ifBlank { "you" },
                                        authorAvatarUrl = if (mask) null else userAvatarUrl,
                                        authorIsSquare = !mask && isSquareAvatar,
                                        authorVerified = !mask && subscriptionTier != SubscriptionTier.FREE,
                                        authorIsGov = !mask && subscriptionTier.isGov,
                                        affiliatedOrg = if (mask) null else userAffiliatedOrg,
                                        affiliatedOrgAvatarUrl = if (mask) null else userAffiliatedOrgAvatarUrl,
                                        campus = campus,
                                        timeAgo = "now",
                                        flair = effectiveFlair,
                                        flairId = flairId,
                                        anonymousMask = mask,
                                        title = title,
                                        body = body,
                                        imageRes = sqMedia.firstOrNull()?.resId,
                                        mediaItems = sqMedia,
                                        linkPreview = linkPreview,
                                        score = 1,
                                        userVote = 1,
                                        joined = true,
                                        commentCount = 0,
                                    ),
                                ) + threads
                                if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                    scope.launch {
                                        val uploadedArr = org.json.JSONArray()
                                        val uploadedItems = mutableListOf<PostMediaItem>()
                                        for (item in sqMedia) {
                                            val rawUrl = item.url
                                            val finalUrl = if (!rawUrl.isNullOrBlank() && (rawUrl.startsWith("content://") || rawUrl.startsWith("file://") || rawUrl.startsWith("/"))) {
                                                KruzSupabaseClient.uploadMediaUri(ctx, "squads", rawUrl, isVideo = item.isVideo, uploadLabel = "Uploading squad media...") ?: rawUrl
                                            } else rawUrl
                                            val thumbUrl = if (item.isVideo && !rawUrl.isNullOrBlank()) {
                                                val thumbBytes = KruzSupabaseClient.extractVideoThumbnailJpeg(ctx, rawUrl)
                                                if (thumbBytes != null && thumbBytes.isNotEmpty()) {
                                                    KruzSupabaseClient.uploadMedia("squads", "thumb_${System.currentTimeMillis()}.jpg", thumbBytes)
                                                } else null
                                            } else null
                                            if (!finalUrl.isNullOrBlank()) {
                                                val mObj = JSONObject()
                                                    .put("url", finalUrl)
                                                    .put("type", if (item.isVideo) "video" else "image")
                                                if (!thumbUrl.isNullOrBlank()) mObj.put("thumbnail_url", thumbUrl)
                                                uploadedArr.put(mObj)
                                                uploadedItems.add(item.copy(url = finalUrl, thumbnailUrl = thumbUrl ?: item.thumbnailUrl))
                                            }
                                        }
                                        val row = JSONObject()
                                            .put("author_id", KruzSupabaseClient.currentUserId)
                                            .put("kind", "squad")
                                            .put("community_slug", cleanSlug)
                                            .put("campus", campus)
                                            .put("title", title)
                                            .put("body", body)
                                            .put("anonymous_mask", mask)
                                            .put("media_json", uploadedArr)
                                        if (linkPreview != null) row.put("link_preview_json", linkPreview.toJsonObject())
                                        if (effectiveFlair.isNotBlank()) row.put("flair", effectiveFlair)
                                        if (!flairId.isNullOrBlank()) row.put("flair_id", flairId)
                                        val inserted = KruzSupabaseClient.insertRow("posts", row)
                                        val realId = inserted?.optString("id")?.takeIf { it.isNotBlank() }
                                        val resFlairColor = inserted?.let { KruzSupabaseClient.optClean(it, "flair_color") }
                                        val resFlairTextColor = inserted?.let { KruzSupabaseClient.optClean(it, "flair_text_color") }
                                        if (realId != null || uploadedItems.isNotEmpty() || resFlairColor != null) {
                                            threads = threads.map { sq ->
                                                if (sq.id != localSqId) sq
                                                else sq.copy(
                                                    id = realId ?: sq.id,
                                                    flairColor = resFlairColor ?: sq.flairColor,
                                                    flairTextColor = resFlairTextColor ?: sq.flairTextColor,
                                                    mediaItems = if (uploadedItems.isNotEmpty()) uploadedItems else sq.mediaItems,
                                                )
                                            }
                                        }
                                    }
                                }
                                activeTab = KruzTab.SQUADS
                                showToast("Posted in $cleanSlug")
                            },
                            onToast = ::showToast,
                            onClose = {
                                quotedPostForCompose = null
                                composeInitialDraft = null
                                composeInitialScheduled = null
                                composeInitialShowDraftsSheet = false
                                showCompose = false
                            },
                        )
                        }
                    }

                    if (showSearch) {
                        KruzOverlayContainer {
                        SearchScreen(
                            posts = posts,
                            reels = reels,
                            threads = threads,
                            communities = communities,
                            isLoading = isHydratingFeed,
                            currentUserHandle = selfHandle,
                            initialQuery = if (initialPreviewRoute == "search_results") "campus" else searchInitialQuery,
                            initialTab = searchInitialTab,
                            onToggleLikePulse = toggleLikePulse,
                            onToggleBookmarkPulse = toggleBookmarkPulse,
                            onOpenRepostMenuPulse = { repostSheetPulse = it },
                            onOpenShareSheetPulse = { shareSheetPulseId = it.id },
                            onOpenPostMarketPulse = ::openMarketForPulsePost,
                            onVotePollPulse = votePollPulse,
                            onVoteSquad = voteSquad,
                            onToggleJoinSquad = toggleJoinSquad,
                            onOpenRepostMenuSquad = { repostSheetSquad = it },
                            onOpenShareSheetSquad = { shareSheetSquadId = it.id },
                            onOpenPostMarketSquad = ::openMarketForSquadThread,
                            onOpenPost = { id ->
                                showSearch = false
                                openPulseCommentId = null
                                activeTab = KruzTab.PULSE
                                openPulsePostId = id
                            },
                            onOpenQuotedPost = openQuotedPostTarget,
                            onOpenReel = {
                                showSearch = false
                                activeTab = KruzTab.REELS
                            },
                            onOpenSquad = { id ->
                                showSearch = false
                                activeTab = KruzTab.SQUADS
                                openSquadPostId = id
                            },
                            onOpenCommunity = { slug ->
                                showSearch = false
                                openSquadPostId = null
                                val norm = if (slug.startsWith("k/", ignoreCase = true)) slug else "k/$slug"
                                selectedSquadCommunity = norm
                                openCommunityPageSlug = norm
                                activeTab = KruzTab.SQUADS
                            },
                            onToggleJoinCommunity = { slug -> toggleJoinCommunityBySlug(slug) },
                            onJoinPublicGroup = { groupId, title ->
                                showSearch = false
                                activeTab = KruzTab.CHAT
                                scope.launch {
                                    KruzSupabaseClient.joinGroupChat(conversationId = groupId)
                                        .onSuccess { showToast("Joined $title") }
                                        .onFailure { err -> showToast(err.message ?: "Opened $title") }
                                }
                            },
                            onOpenProfile = { handle ->
                                showSearch = false
                                profileHandle = handle
                                profileInitialTab = 0
                                profileInitialConnectionsTab = null
                                showProfile = true
                            },
                            onClose = { showSearch = false },
                            onToast = ::showToast,
                        )
                        }
                    }

                    val activeStoryIdx = openStoryIdx
                    if (activeStoryIdx != null) {
                        KruzOverlayContainer {
                        val allGroups = buildList {
                            selfStory?.takeIf { it.slides.isNotEmpty() }?.let { add(it) }
                            addAll(stories)
                        }
                        val resolvedStart = when {
                            activeStoryIdx == -1 -> 0
                            selfStory?.slides?.isNotEmpty() == true -> activeStoryIdx + 1
                            else -> activeStoryIdx
                        }
                        StoryViewerOverlay(
                            groups = allGroups,
                            initialGroupIdx = resolvedStart.coerceIn(0, (allGroups.size - 1).coerceAtLeast(0)),
                            initialSlideIdx = openStorySlideIdx,
                            autoAdvance = initialPreviewRoute != "story_viewer",
                            onMarkSeen = { gid ->
                                if (selfStory?.id == gid) {
                                    selfStory = selfStory?.copy(seen = true)
                                } else {
                                    stories = stories.map { if (it.id == gid) it.copy(seen = true) else it }
                                }
                            },
                            onViewSlide = { gid, sid ->
                                if (!isRobolectric && KruzSupabaseClient.isSignedIn && sid.length == 36) {
                                    scope.launch {
                                        KruzSupabaseClient.recordStoryView(sid).onSuccess { res ->
                                            val vc = res.optInt("views_count", -1)
                                            if (vc >= 0) {
                                                stories = stories.map { g ->
                                                    if (g.id != gid) g else g.copy(slides = g.slides.map { s -> if (s.id == sid) s.copy(viewsCount = vc) else s })
                                                }
                                            }
                                        }
                                    }
                                }
                            },
                            onLoadViewers = { sid ->
                                if (!isRobolectric && KruzSupabaseClient.isSignedIn && sid.length == 36) {
                                    val arr = KruzSupabaseClient.listStoryViewers(sid)
                                    buildList {
                                        for (vi in 0 until arr.length()) {
                                            val v = arr.optJSONObject(vi) ?: continue
                                            val vTier = parseTier(KruzSupabaseClient.optClean(v, "account_tier"))
                                            add(
                                                StoryViewerItem(
                                                    id = v.optString("id"),
                                                    handle = v.optString("handle"),
                                                    displayName = KruzSupabaseClient.optClean(v, "display_name") ?: v.optString("handle"),
                                                    avatarUrl = KruzSupabaseClient.optClean(v, "avatar_url"),
                                                    isSquareAvatar = vTier.isOrg && KruzSupabaseClient.optClean(v, "avatar_shape") == "square",
                                                    verified = vTier != SubscriptionTier.FREE,
                                                    isOrg = vTier.isOrg,
                                                    isGov = vTier.isGov,
                                                    affiliatedOrg = KruzSupabaseClient.optClean(v, "affiliated_org"),
                                                    affiliatedOrgAvatarUrl = KruzSupabaseClient.optClean(v, "affiliated_org_avatar_url"),
                                                    liked = v.optBoolean("liked", false),
                                                    viewedAt = fmtRelativeTime(KruzSupabaseClient.optClean(v, "viewed_at")),
                                                ),
                                            )
                                        }
                                    }
                                } else emptyList()
                            },
                            onToggleSlideLike = { gid, sid ->
                                stories = stories.map { g ->
                                    if (g.id == gid) g.copy(slides = g.slides.map { s -> if (s.id == sid) s.copy(liked = !s.liked) else s })
                                    else g
                                }
                                if (!isRobolectric && KruzSupabaseClient.isSignedIn && sid.length == 36) {
                                    scope.launch {
                                        KruzSupabaseClient.toggleStoryLike(sid).onSuccess { res ->
                                            val lk = res.optBoolean("liked", false)
                                            val vc = res.optInt("views_count", -1)
                                            stories = stories.map { g ->
                                                if (g.id != gid) g else g.copy(slides = g.slides.map { s ->
                                                    if (s.id == sid) s.copy(liked = lk, viewsCount = if (vc >= 0) vc else s.viewsCount) else s
                                                })
                                            }
                                        }
                                    }
                                }
                            },
                            onSendReply = { group, slide, text ->
                                val att = StoryReplyAttachment(
                                    storyId = slide.id,
                                    authorName = group.authorName,
                                    authorHandle = group.handle,
                                    slideType = slide.type,
                                    mediaUrl = slide.mediaUri,
                                    caption = slide.caption,
                                    textOverlay = slide.textOverlay,
                                    bgHexStart = slide.bgHexStart,
                                    bgHexEnd = slide.bgHexEnd,
                                )
                                val existing = chats.find {
                                    (group.id.length == 36 && it.peerUserId == group.id) ||
                                        (group.handle.isNotBlank() && it.peerHandle.equals(group.handle, ignoreCase = true)) ||
                                        it.name.equals(group.authorName, ignoreCase = true)
                                }
                                val replyEntry = ChatMessageItem(
                                    id = "st-rep-${System.currentTimeMillis()}",
                                    sender = "me",
                                    senderName = userName,
                                    text = text,
                                    time = "now",
                                    storyReply = att,
                                )
                                if (existing != null) {
                                    chats = chats.map {
                                        if (it.id == existing.id) it.copy(messages = it.messages + replyEntry, subtitle = "Replied to story: $text", lastTime = "now") else it
                                    }
                                }
                                if (!isRobolectric && KruzSupabaseClient.isSignedIn && group.id.length == 36) {
                                    scope.launch {
                                        val cid = existing?.id?.takeIf { it.length == 36 }
                                            ?: KruzSupabaseClient.startOrGetDm(group.id).getOrNull()?.takeIf { it.length == 36 }
                                        if (cid != null) {
                                            KruzSupabaseClient.sendMessage(cid, text, storyReply = storyReplyToJson(att))
                                        }
                                    }
                                }
                                showToast("Replied to ${group.authorName.substringBefore(" ")}")
                            },
                            onOpenComposer = {
                                openStoryIdx = null
                                storySharedPostForComposer = null
                                showStoryComposer = true
                            },
                            onOpenSharedPost = { kind, pid ->
                                openStoryIdx = null
                                openContentTarget(pid, null, kind, null)
                            },
                            onDeleteSlide = { gid, sid ->
                                if (selfStory?.id == gid) {
                                    val rem = selfStory!!.slides.filterNot { it.id == sid }
                                    selfStory = if (rem.isEmpty()) null else selfStory!!.copy(slides = rem)
                                    if (rem.isEmpty()) openStoryIdx = null
                                }
                                if (!isRobolectric && KruzSupabaseClient.isSignedIn && sid.length == 36) {
                                    scope.launch { KruzSupabaseClient.deleteOwnStory(sid) }
                                }
                            },
                            onToast = ::showToast,
                            onClose = { openStoryIdx = null; openStorySlideIdx = 0 },
                        )
                        }
                    }

                    if (showStoryComposer) {
                        KruzOverlayContainer {
                        StoryComposerOverlay(
                            campus = campus,
                            initialSharedPost = storySharedPostForComposer,
                            onPostToFeed = { uriStr, isVid, cap ->
                                val selfInit = userName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).ifBlank { "K" }
                                val localId = "p-cam-${System.currentTimeMillis()}"
                                val mediaItem = PostMediaItem(url = uriStr, isVideo = isVid)
                                posts = listOf(
                                    PulsePostItem(
                                        id = localId,
                                        authorName = userName.ifBlank { "You" },
                                        handle = selfHandle.ifBlank { "you" },
                                        campus = campus,
                                        initials = selfInit,
                                        accentHex = 0xFF2E323B,
                                        avatarRes = userAvatarRes,
                                        avatarUrl = userAvatarUrl,
                                        isSquareAvatar = isSquareAvatar,
                                        verified = subscriptionTier != SubscriptionTier.FREE,
                                        isGov = subscriptionTier.isGov,
                                        affiliatedOrg = userAffiliatedOrg,
                                        affiliatedOrgAvatarUrl = userAffiliatedOrgAvatarUrl,
                                        timeAgo = "now",
                                        timestampFull = "Just now",
                                        category = "for-you",
                                        body = cap,
                                        mediaItems = listOf(mediaItem),
                                        views = 1,
                                        likes = 0,
                                        reposts = 0,
                                    ),
                                ) + posts
                                showStoryComposer = false
                                activeTab = KruzTab.PULSE
                                showToast("Posted to feed")
                                if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                    scope.launch {
                                        val finalUrl = if (uriStr.startsWith("content://") || uriStr.startsWith("file://") || uriStr.startsWith("/")) {
                                            KruzSupabaseClient.uploadMediaUri(ctx, "posts", uriStr, isVideo = isVid, uploadLabel = "Uploading post media...")
                                        } else uriStr
                                        if (finalUrl.isNullOrBlank()) {
                                            showToast("Media upload failed — saved locally")
                                            return@launch
                                        }
                                        val thumbUrl = if (isVid) {
                                            val thumbBytes = KruzSupabaseClient.extractVideoThumbnailJpeg(ctx, uriStr)
                                            if (thumbBytes != null && thumbBytes.isNotEmpty()) {
                                                KruzSupabaseClient.uploadMedia("posts", "thumb_${System.currentTimeMillis()}.jpg", thumbBytes)
                                            } else null
                                        } else null
                                        val camObj = JSONObject()
                                            .put("url", finalUrl)
                                            .put("type", if (isVid) "video" else "image")
                                        if (!thumbUrl.isNullOrBlank()) camObj.put("thumbnail_url", thumbUrl)
                                        val uploadedJson = org.json.JSONArray().put(camObj)
                                        val row = JSONObject()
                                            .put("author_id", KruzSupabaseClient.currentUserId)
                                            .put("kind", "pulse")
                                            .put("campus", campus)
                                            .put("body", cap)
                                            .put("media_json", uploadedJson)
                                        val inserted = KruzSupabaseClient.insertRow("posts", row)
                                        val realId = inserted?.optString("id")?.takeIf { it.isNotBlank() }
                                        if (realId != null) {
                                            posts = posts.map {
                                                if (it.id == localId) it.copy(
                                                    id = realId,
                                                    mediaItems = listOf(PostMediaItem(url = finalUrl, thumbnailUrl = thumbUrl, isVideo = isVid)),
                                                ) else it
                                            }
                                        }
                                    }
                                }
                            },
                            onPublish = { slide, isCloseFriends ->
                                val prev = selfStory
                                val myUid = KruzSupabaseClient.currentUserId ?: "st-self"
                                val optimisticSlide = slide.copy(timeAgo = "now")
                                selfStory = if (prev != null) {
                                    prev.copy(
                                        avatarUrl = userAvatarUrl,
                                        isSquareAvatar = isSquareAvatar,
                                        verified = subscriptionTier != SubscriptionTier.FREE,
                                        isGov = subscriptionTier.isGov,
                                        affiliatedOrg = userAffiliatedOrg,
                                        affiliatedOrgAvatarUrl = userAffiliatedOrgAvatarUrl,
                                        isCloseFriends = isCloseFriends,
                                        seen = false,
                                        slides = listOf(optimisticSlide) + prev.slides,
                                    )
                                } else {
                                    StoryUserGroup(
                                        id = myUid,
                                        authorName = userName.ifBlank { "You" },
                                        handle = selfHandle.ifBlank { "you" },
                                        campus = campus,
                                        initials = userName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).ifBlank { "K" },
                                        accentHex = 0xFF2E323B,
                                        avatarRes = userAvatarRes,
                                        avatarUrl = userAvatarUrl,
                                        isSquareAvatar = isSquareAvatar,
                                        verified = subscriptionTier != SubscriptionTier.FREE,
                                        isGov = subscriptionTier.isGov,
                                        affiliatedOrg = userAffiliatedOrg,
                                        affiliatedOrgAvatarUrl = userAffiliatedOrgAvatarUrl,
                                        isCloseFriends = isCloseFriends,
                                        isSelf = true,
                                        seen = false,
                                        slides = listOf(optimisticSlide),
                                    )
                                }
                                if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                    scope.launch {
                                        val finalMediaUrl = optimisticSlide.mediaUri?.takeIf { it.isNotBlank() }?.let { raw ->
                                            if (raw.startsWith("content://") || raw.startsWith("file://") || raw.startsWith("/")) {
                                                KruzSupabaseClient.uploadMediaUri(ctx, "stories", raw, isVideo = optimisticSlide.type == "video", uploadLabel = "Uploading story...") ?: raw
                                            } else raw
                                        }
                                        val expiresIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
                                            timeZone = java.util.TimeZone.getTimeZone("UTC")
                                        }.format(java.util.Date(System.currentTimeMillis() + 24L * 3600L * 1000L))
                                        val payload = JSONObject()
                                            .put("author_id", KruzSupabaseClient.currentUserId)
                                            .put("slide_type", optimisticSlide.type.ifBlank { if (finalMediaUrl != null) "photo" else "text" })
                                            .put("media_url", finalMediaUrl ?: JSONObject.NULL)
                                            .put("caption", optimisticSlide.caption)
                                            .put("text_overlay", optimisticSlide.textOverlay)
                                            .put("text_style", optimisticSlide.textStyle)
                                            .put("text_offset_x", optimisticSlide.textOffsetX.toDouble())
                                            .put("text_offset_y", optimisticSlide.textOffsetY.toDouble())
                                            .put("location_label", optimisticSlide.campusSticker ?: JSONObject.NULL)
                                            .put("location_style", optimisticSlide.locationStyle)
                                            .put("location_offset_x", optimisticSlide.locationOffsetX.toDouble())
                                            .put("location_offset_y", optimisticSlide.locationOffsetY.toDouble())
                                            .put("music_tag", optimisticSlide.musicTag ?: JSONObject.NULL)
                                            .put("is_close_friends", isCloseFriends)
                                            .put("bg_hex_start", com.kruz.app.media.storyHexLongToCss(optimisticSlide.bgHexStart))
                                            .put("bg_hex_end", com.kruz.app.media.storyHexLongToCss(optimisticSlide.bgHexEnd))
                                            .put("media_fit", optimisticSlide.mediaFit)
                                            .put("shared_post", optimisticSlide.sharedPost?.let { com.kruz.app.media.storySharedPostToJson(it) } ?: JSONObject.NULL)
                                            .put("stickers_json", runCatching { org.json.JSONArray(optimisticSlide.stickersJson.ifBlank { "[]" }) }.getOrDefault(org.json.JSONArray()))
                                            .put("filter_id", optimisticSlide.filterId ?: JSONObject.NULL)
                                            .put("expires_at", expiresIso)
                                        val inserted = KruzSupabaseClient.insertRow("stories", payload)
                                        val realId = inserted?.optString("id")?.takeIf { it.isNotBlank() }
                                        if (realId != null) {
                                            selfStory = selfStory?.let { g ->
                                                g.copy(slides = g.slides.map { s ->
                                                    if (s.id == optimisticSlide.id) s.copy(id = realId, mediaUri = finalMediaUrl ?: s.mediaUri) else s
                                                })
                                            }
                                        } else {
                                            selfStory = prev
                                            showToast("Story failed to save — please try again")
                                        }
                                    }
                                }
                                storySharedPostForComposer = null
                                showStoryComposer = false
                                showToast(if (isCloseFriends) "Shared to Close Friends" else "Story published")
                            },
                            onClose = {
                                storySharedPostForComposer = null
                                showStoryComposer = false
                            },
                        )
                        }
                    }
                    }
                    renderComposerAndStory()

                    val renderActiveSheets: @Composable BoxScope.() -> Unit = {
                        activePostAnalyticsId?.let { targetPostId ->
                            KruzOverlayContainer {
                                com.kruz.app.ui.components.KruzPostAnalyticsSheet(
                                    postId = targetPostId,
                                    onClose = { activePostAnalyticsId = null },
                                    onOpenPost = { pid ->
                                        activePostAnalyticsId = null
                                        if (threads.any { it.id == pid }) {
                                            activeSheet = null
                                            openSquadPostId = pid
                                            activeTab = KruzTab.SQUADS
                                        } else if (reels.any { it.id == pid }) {
                                            activeSheet = null
                                            openReelId = pid
                                            activeTab = KruzTab.REELS
                                        } else {
                                            activeSheet = null
                                            openPulsePostId = pid
                                            activeTab = KruzTab.PULSE
                                        }
                                    },
                                )
                            }
                        }
                        if (activeSheet != null) {
                            KruzOverlayContainer {
                    when (activeSheet) {
                        "premium", "premium_org" -> PremiumScreen(
                            currentTier = subscriptionTier,
                            initialTab = if (activeSheet == "premium_org") "organizations" else "individual",
                            availableWalletKobo = monetizationStatus?.availableKobo ?: 0L,
                            hasWalletPin = monetizationStatus?.hasPin ?: false,
                            onNeedPin = { rootShowPinSheet = true },
                            onSelectTier = { next ->
                                subscriptionTier = next
                                isSquareAvatar = next.isOrg
                            },
                            onClose = { activeSheet = null },
                            onToast = ::showToast,
                        )
                        "creator_studio", "post_market", "analytics" -> CreatorStudioScreen(
                            initialView = when (activeSheet) {
                                "post_market" -> "market"
                                "analytics" -> "analytics"
                                else -> creatorStudioInitialView
                            },
                            currentTier = subscriptionTier,
                            currentUserName = userName,
                            currentUserHandle = selfHandle,
                            currentUserCampus = campus,
                            currentUserAvatarUrl = userAvatarUrl,
                            currentUserIsSquare = isSquareAvatar,
                            currentUserAffiliatedOrg = userAffiliatedOrg,
                            currentUserAffiliatedOrgAvatarUrl = userAffiliatedOrgAvatarUrl,
                            posts = posts,
                            squads = threads,
                            communities = communities,
                            reels = reels,
                            followersCount = followersCount,
                            marketAssets = marketAssets,
                            inspiration = emptyList(),
                            kzBalance = kzBalance,
                            monetizationStatus = monetizationStatus,
                            onRefreshMonetization = {
                                if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                    scope.launch {
                                        KruzSupabaseClient.fetchMonetizationStatus().onSuccess {
                                            monetizationStatus = parseMonetizationStatusJson(it)
                                        }
                                    }
                                }
                            },
                            onTradeMarket = ::handleTradeMarket,
                            onSendTraderChat = ::handleSendTraderChat,
                            onOpenWallet = { activeSheet = "wallet" },
                            onOpenPremium = { activeSheet = "premium" },
                            onOpenPostAnalytics = { postId -> activePostAnalyticsId = postId },
                            onOpenPost = { postId, kind ->
                                activeSheet = null
                                openContentTarget(postId, null, kind, null)
                            },
                            onUseIdea = { title ->
                                activeSheet = null
                                composeInitialMode = "Post"
                                showCompose = true
                                showToast("Loaded hook: ${title.take(24)}…")
                            },
                            drafts = savedDrafts,
                            scheduledPosts = scheduledPosts,
                            onOpenDraft = { draft ->
                                activeSheet = null
                                composeInitialScheduled = null
                                composeInitialDraft = draft
                                composeInitialShowDraftsSheet = false
                                composeInitialMode = when (draft.kind.lowercase()) {
                                    "squad" -> "Squad"
                                    "reel" -> "Reel"
                                    else -> "Post"
                                }
                                showCompose = true
                            },
                            onEditScheduledPost = { sp ->
                                activeSheet = null
                                composeInitialDraft = null
                                composeInitialScheduled = sp
                                composeInitialShowDraftsSheet = false
                                composeInitialMode = when (sp.kind.lowercase()) {
                                    "squad" -> "Squad"
                                    "reel" -> "Reel"
                                    else -> "Post"
                                }
                                showCompose = true
                            },
                            onDeleteDraft = { id ->
                                savedDrafts = savedDrafts.filterNot { it.id == id }
                                com.kruz.app.push.KruzDraftReminderScheduler.cancelReminder(ctx, id)
                                if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                    scope.launch { KruzSupabaseClient.deletePostDraft(id) }
                                }
                            },
                            onToggleDraftReminder = { draft, nextReminderIso ->
                                val updated = draft.copy(reminderAt = nextReminderIso, reminderEnabled = !nextReminderIso.isNullOrBlank())
                                savedDrafts = savedDrafts.map { if (it.id == draft.id) updated else it }
                                if (nextReminderIso != null) {
                                    com.kruz.app.push.KruzDraftReminderScheduler.scheduleReminder(ctx, updated)
                                    showToast("Draft reminder scheduled")
                                } else {
                                    com.kruz.app.push.KruzDraftReminderScheduler.cancelReminder(ctx, draft.id)
                                    showToast("Draft reminder turned off")
                                }
                                if (!isRobolectric && KruzSupabaseClient.isSignedIn && Regex("^[0-9a-fA-F-]{36}$").matches(draft.id)) {
                                    scope.launch {
                                        KruzSupabaseClient.savePostDraft(
                                            draftId = draft.id,
                                            kind = draft.kind,
                                            title = draft.title,
                                            body = draft.body,
                                            communitySlug = draft.communitySlug,
                                            flair = draft.flair,
                                            replyPolicy = draft.replyPolicy,
                                            mediaUrls = draft.mediaUrls,
                                            threadItems = draft.threadItems,
                                            pollJson = draft.pollJson,
                                            reminderAt = nextReminderIso,
                                        )
                                    }
                                }
                            },
                            onReschedulePost = { postId, newIso, whenLabel ->
                                scheduledPosts = scheduledPosts.map { if (it.id == postId) it.copy(scheduledFor = newIso) else it }
                                if (!isRobolectric && KruzSupabaseClient.isSignedIn && Regex("^[0-9a-fA-F-]{36}$").matches(postId)) {
                                    scope.launch { KruzSupabaseClient.updateOwnScheduledPost(postId = postId, scheduledForIso = newIso) }
                                }
                                showToast("Rescheduled for $whenLabel")
                            },
                            onPublishScheduledNow = handlePublishScheduledNow,
                            onDeleteScheduledPost = { postId ->
                                scheduledPosts = scheduledPosts.filterNot { it.id == postId }
                                if (!isRobolectric && KruzSupabaseClient.isSignedIn && Regex("^[0-9a-fA-F-]{36}$").matches(postId)) {
                                    scope.launch { KruzSupabaseClient.deleteRow("posts", "id=eq.$postId") }
                                }
                            },
                            onClose = {
                                creatorStudioInitialView = "home"
                                activeSheet = null
                            },
                            onToast = ::showToast,
                        )
                        "wallet" -> WalletScreen(
                            initialSection = walletInitialSection,
                            kzBalance = kzBalance,
                            lifetimeEarnedKz = lifetimeEarnedKz,
                            streakCount = streakCount,
                            claimedToday = claimedToday,
                            positions = marketAssets,
                            transactions = walletTxs,
                            monetizationStatus = monetizationStatus,
                            onRefreshMonetization = {
                                if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                    scope.launch {
                                        KruzSupabaseClient.fetchMonetizationStatus().onSuccess {
                                            monetizationStatus = parseMonetizationStatusJson(it)
                                        }
                                    }
                                }
                            },
                            onClaimDaily = { reward ->
                                if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                    scope.launch {
                                        KruzSupabaseClient.claimDailyKzReward().onSuccess { res ->
                                            if (res.optBoolean("ok", false)) {
                                                val got = res.optDouble("reward_kz", reward)
                                                val st = res.optInt("streak_count", streakCount + 1)
                                                kzBalance += got
                                                lifetimeEarnedKz += got
                                                streakCount = st
                                                claimedToday = true
                                                val txArr = KruzSupabaseClient.fetchWalletTransactions(40)
                                                walletTxs = buildList {
                                                    for (ti in 0 until txArr.length()) {
                                                        val t = txArr.optJSONObject(ti) ?: continue
                                                        add(
                                                            WalletTransactionItem(
                                                                id = t.optString("id"),
                                                                title = t.optString("title"),
                                                                subtitle = t.optString("subtitle"),
                                                                amountKz = t.optDouble("amount_kz", 0.0),
                                                                category = t.optString("category", "claims"),
                                                                timeAgo = fmtRelativeTime(KruzSupabaseClient.optClean(t, "created_at")),
                                                            ),
                                                        )
                                                    }
                                                }
                                                showToast("Claimed +${got.toInt()} KZ · Day $st streak")
                                            } else if (res.optBoolean("already_claimed", false)) {
                                                claimedToday = true
                                                showToast("Already claimed today")
                                            }
                                        }.onFailure { err ->
                                            showToast(err.message ?: "Could not claim reward")
                                        }
                                    }
                                } else {
                                    kzBalance += reward
                                    lifetimeEarnedKz += reward
                                    streakCount += 1
                                    claimedToday = true
                                    walletTxs = listOf(
                                        WalletTransactionItem("wt-${System.currentTimeMillis()}", "Daily Streak Reward (Day $streakCount)", "Non-cash Kruz Points bonus", reward, "claims", "now"),
                                    ) + walletTxs
                                }
                            },
                            onOpenPostMarket = { activeSheet = "post_market" },
                            onOpenPremium = { activeSheet = "premium" },
                            onOpenAsset = { id -> openMarketAssetId = id },
                            onClose = { walletInitialSection = "cash"; activeSheet = null },
                            onToast = ::showToast,
                        )
                        "bookmarks" -> BookmarksScreen(
                            posts = posts,
                            squads = threads,
                            reels = reels,
                            communities = communities,
                            savedComments = bookmarkedComments,
                            userHandle = selfHandle,
                            onOpenProfile = { targetHandle ->
                                activeSheet = null
                                profileHandle = targetHandle
                                profileInitialTab = 0
                                profileInitialEdit = false
                                profileInitialConnectionsTab = null
                                showProfile = true
                            },
                            onOpenCommunity = { slug ->
                                activeSheet = null
                                showProfile = false
                                val norm = if (slug.startsWith("k/", ignoreCase = true)) slug else "k/$slug"
                                selectedSquadCommunity = norm
                                openCommunityPageSlug = norm
                                activeTab = KruzTab.SQUADS
                            },
                            onSearchHashtag = { tag ->
                                activeSheet = null
                                showProfile = false
                                searchInitialQuery = tag
                                searchInitialTab = 1
                                showSearch = true
                            },
                            onToggleLikePulse = toggleLikePulse,
                            onOpenRepostMenuPulse = { repostSheetPulse = it },
                            onOpenShareSheetPulse = { shareSheetPulseId = it.id },
                            onOpenPostMarketPulse = ::openMarketForPulsePost,
                            onVotePollPulse = votePollPulse,
                            onVoteSquad = voteSquad,
                            onToggleJoinSquad = toggleJoinSquad,
                            onOpenRepostMenuSquad = { repostSheetSquad = it },
                            onOpenShareSheetSquad = { shareSheetSquadId = it.id },
                            onOpenPostMarketSquad = ::openMarketForSquadThread,
                            onOpenPulsePost = { id ->
                                activeSheet = null
                                showProfile = false
                                activeTab = KruzTab.PULSE
                                openPulsePostId = id
                            },
                            onOpenSquadPost = { id ->
                                activeSheet = null
                                showProfile = false
                                activeTab = KruzTab.SQUADS
                                openSquadPostId = id
                            },
                            onOpenReels = {
                                activeSheet = null
                                showProfile = false
                                activeTab = KruzTab.REELS
                            },
                            onOpenCommentPost = { postKind, postId, commentId ->
                                openContentTarget(postId, commentId, postKind, null)
                            },
                            onOpenQuotedPost = openQuotedPostTarget,
                            onToggleBookmarkPulse = { id ->
                                val nowSaved = posts.find { it.id == id }?.bookmarked != true
                                posts = posts.map { if (it.id == id) it.copy(bookmarked = nowSaved) else it }
                                if (KruzSupabaseClient.isSignedIn) {
                                    scope.launch { KruzSupabaseClient.togglePostEngagement(id, "bookmark", nowSaved) }
                                }
                                showToast(if (nowSaved) "Added to Bookmarks" else "Removed from Bookmarks")
                            },
                            onToggleBookmarkSquad = { id ->
                                val nowSaved = threads.find { it.id == id }?.bookmarked != true
                                threads = threads.map { if (it.id == id) it.copy(bookmarked = nowSaved) else it }
                                if (KruzSupabaseClient.isSignedIn) {
                                    scope.launch { KruzSupabaseClient.togglePostEngagement(id, "bookmark", nowSaved) }
                                }
                                showToast(if (nowSaved) "Added to Bookmarks" else "Removed from Bookmarks")
                            },
                            onToggleBookmarkReel = { id ->
                                val nowSaved = reels.find { it.id == id }?.bookmarked != true
                                reels = reels.map { if (it.id == id) it.copy(bookmarked = nowSaved) else it }
                                if (KruzSupabaseClient.isSignedIn) {
                                    scope.launch { KruzSupabaseClient.togglePostEngagement(id, "bookmark", nowSaved) }
                                }
                                showToast(if (nowSaved) "Added to Bookmarks" else "Removed from Bookmarks")
                            },
                            onToggleBookmarkComment = { commentId ->
                                bookmarkedComments = bookmarkedComments.filterNot { it.id == commentId }
                                posts = posts.map { p -> p.copy(replies = updateReplyTree(p.replies, commentId) { it.copy(bookmarked = false) }) }
                                threads = threads.map { t -> t.copy(comments = updateSquadCommentTree(t.comments, commentId) { it.copy(bookmarked = false) }) }
                                reels = reels.map { r -> r.copy(comments = r.comments.map { c -> if (c.id == commentId) c.copy(bookmarked = false) else c.copy(replies = c.replies.map { rep -> if (rep.id == commentId) rep.copy(bookmarked = false) else rep }) }) }
                                if (KruzSupabaseClient.isSignedIn && commentId.length == 36) {
                                    scope.launch { KruzSupabaseClient.toggleCommentEngagement(commentId, "bookmark") }
                                }
                                showToast("Removed from Bookmarks")
                            },
                            onClearAll = {
                                val pIds = posts.filter { it.bookmarked }.map { it.id }
                                val tIds = threads.filter { it.bookmarked }.map { it.id }
                                val rIds = reels.filter { it.bookmarked }.map { it.id }
                                val cIds = bookmarkedComments.map { it.id }
                                posts = posts.map { it.copy(bookmarked = false) }
                                threads = threads.map { it.copy(bookmarked = false) }
                                reels = reels.map { it.copy(bookmarked = false) }
                                bookmarkedComments = emptyList()
                                if (KruzSupabaseClient.isSignedIn) {
                                    scope.launch {
                                        (pIds + tIds + rIds).forEach { KruzSupabaseClient.togglePostEngagement(it, "bookmark", false) }
                                        cIds.filter { it.length == 36 }.forEach { KruzSupabaseClient.toggleCommentEngagement(it, "bookmark") }
                                    }
                                }
                                showToast("Cleared all bookmarks")
                            },
                            onBack = { activeSheet = null },
                        )
                        "settings" -> SettingsPrivacySheet(
                            campus = campus,
                            userName = userName,
                            userHandle = selfHandle,
                            userEmail = userEmail,
                            userId = KruzSupabaseClient.currentUserId.orEmpty(),
                            userBio = userBio,
                            userDept = userDept,
                            userLevel = userLevel,
                            userLocation = userLocation,
                            userWebsite = userWebsite,
                            userAvatarRes = userAvatarRes,
                            userAvatarUrl = userAvatarUrl,
                            joinedDate = userJoinedDate,
                            verifiedSince = userVerifiedSince,
                            subscriptionTier = subscriptionTier,
                            affiliatedOrg = userAffiliatedOrg,
                            affiliatedOrgAvatarUrl = userAffiliatedOrgAvatarUrl,
                            followersCount = followersCount,
                            followingCount = followingCount,
                            karmaCount = karmaCount,
                            kzBalance = kzBalance,
                            initialSection = settingsInitialSection,
                            themeMode = themeMode,
                            dataSaver = dataSaver,
                            isSquareAvatar = isSquareAvatar && subscriptionTier.isOrg,
                            isOrgAccount = subscriptionTier.isOrg,
                            bookmarkedCount = bookmarkedCount,
                            aiSwitches = aiSwitches,
                            notifPrefs = notifPrefs,
                            osNotificationsEnabled = osNotifEnabled,
                            onRequestOsNotifications = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    runCatching { notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                                } else {
                                    runCatching {
                                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                            putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                                        }
                                        ctx.startActivity(intent)
                                    }
                                }
                            },
                            onUpdateNotifPrefs = { next ->
                                notifPrefs = next
                                if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                    scope.launch {
                                        val rpcOk = KruzSupabaseClient.updateNotificationPreferences(next.toJson())
                                        if (!rpcOk) {
                                            KruzSupabaseClient.updateProfile(JSONObject().put("notification_preferences", next.toJson()))
                                        }
                                    }
                                }
                            },
                            onSendTestNotification = {
                                val testId = "test-${System.currentTimeMillis()}"
                                liveNotifBanner = NotificationItem(
                                    id = testId,
                                    type = "account",
                                    category = "account",
                                    actorName = "Kruz",
                                    actorHandle = "kruz",
                                    actorInitials = "K",
                                    accentHex = 0xFFFF4F04,
                                    title = "Kruz Notifications Active",
                                    body = "You're all set to receive live alerts.",
                                    timeAgo = "now",
                                    read = false,
                                    targetTab = "notifications",
                                )
                                scope.launch {
                                    delay(4200)
                                    if (liveNotifBanner?.id == testId) liveNotifBanner = null
                                }
                                com.kruz.app.push.KruzNotificationHelper.ensureChannels(ctx)
                                val enabled = checkOsNotifEnabled(ctx)
                                osNotifEnabled = enabled
                                if (enabled) {
                                    com.kruz.app.push.KruzNotificationHelper.showNotification(
                                        ctx,
                                        "Kruz Notifications Active",
                                        "You're all set to receive live alerts.",
                                        com.kruz.app.push.KruzNotificationHelper.CHANNEL_SOCIAL,
                                        kind = "account",
                                        targetTab = "notifications",
                                    )
                                }
                                com.kruz.app.push.KruzFirebaseMessagingService.trySyncFcmToken(ctx)
                                if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                    scope.launch {
                                        val sent = KruzSupabaseClient.sendTestPushNotification()
                                            .getOrNull()?.optInt("sent", 0) ?: 0
                                        showToast(
                                            when {
                                                sent > 0 -> "Live push alert sent"
                                                enabled -> "Test notification sent"
                                                else -> "Enable device notifications in Settings"
                                            },
                                        )
                                    }
                                } else {
                                    showToast(if (enabled) "Test notification sent" else "Enable device notifications in Settings")
                                }
                            },
                            onEditProfile = {
                                settingsInitialSection = null
                                activeSheet = null
                                profileHandle = selfHandle
                                profileInitialTab = 0
                                profileInitialConnectionsTab = null
                                showProfile = true
                            },
                            onOpenPremium = {
                                settingsInitialSection = null
                                activeSheet = "premium"
                            },
                            onSwitchAccount = {
                                settingsInitialSection = null
                                activeSheet = null
                                showAccountSwitcher = true
                            },
                            onSendPasswordReset = {
                                scope.launch {
                                    val ok = userEmail.isNotBlank() && KruzSupabaseClient.sendPasswordResetEmail(userEmail)
                                    showToast(if (ok) "Password reset link sent to $userEmail" else "Could not send reset email")
                                }
                            },
                            onChangeTheme = { mode ->
                                themeMode = mode
                                saveDeviceTheme(ctx, mode)
                                showToast("Theme: ${mode.label}")
                                if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                    val modeStr = when (mode) {
                                        KruzThemeMode.OLED -> "oled"
                                        KruzThemeMode.LIGHT -> "light"
                                        else -> "dark"
                                    }
                                    scope.launch { KruzSupabaseClient.updateProfile(JSONObject().put("theme_mode", modeStr)) }
                                }
                            },
                            onToggleDataSaver = { next ->
                                dataSaver = next
                                if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                    scope.launch { KruzSupabaseClient.updateProfile(JSONObject().put("data_saver", next)) }
                                }
                            },
                            onChangeAvatarShape = { nextSq ->
                                if (subscriptionTier.isOrg) {
                                    isSquareAvatar = nextSq
                                    propagateSelfProfile(nextSquare = nextSq)
                                    if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                        scope.launch {
                                            KruzSupabaseClient.updateProfile(JSONObject().put("avatar_shape", if (nextSq) "square" else "circle"))
                                        }
                                    }
                                }
                            },
                            onToggleAiSwitch = { key ->
                                val nextSwitches = aiSwitches.map { if (it.key == key) it.copy(enabled = !it.enabled) else it }
                                aiSwitches = nextSwitches
                                if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                    val aiJson = JSONObject()
                                    nextSwitches.forEach { sw -> aiJson.put(sw.key, sw.enabled) }
                                    scope.launch { KruzSupabaseClient.updateProfile(JSONObject().put("ai_preferences", aiJson)) }
                                }
                            },
                            isCheckingUpdates = appUpdateState is com.kruz.app.update.KruzUpdateState.Checking,
                            onCheckForUpdates = if (com.kruz.app.update.KruzAppUpdater.isSupported) {
                                {
                                    scope.launch {
                                        appUpdateState = com.kruz.app.update.KruzUpdateState.Checking
                                        val res = com.kruz.app.update.KruzAppUpdater.checkForUpdate(ctx, force = true)
                                        when (res) {
                                            is com.kruz.app.update.KruzUpdateState.Available -> {
                                                val cached = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                    com.kruz.app.update.KruzAppUpdater.getPendingDownloadedUpdate(ctx)
                                                }
                                                appUpdateState = if (cached != null && cached.info.versionCode == res.info.versionCode) {
                                                    if (com.kruz.app.update.KruzAppUpdater.canInstallPackages(ctx)) {
                                                        com.kruz.app.update.KruzUpdateState.ReadyToInstall(cached.info, cached.filePath)
                                                    } else {
                                                        com.kruz.app.update.KruzUpdateState.NeedsInstallPermission(cached.info, cached.filePath)
                                                    }
                                                } else {
                                                    res
                                                }
                                                showUpdateSheet = true
                                            }
                                            is com.kruz.app.update.KruzUpdateState.UpToDate -> {
                                                appUpdateState = res
                                                showToast("You're on the latest version")
                                            }
                                            is com.kruz.app.update.KruzUpdateState.Error -> {
                                                appUpdateState = res
                                                showToast(res.message)
                                            }
                                            else -> appUpdateState = res
                                        }
                                    }
                                }
                            } else null,
                            onLogout = {
                                val outUid = KruzSupabaseClient.currentUserId
                                val outTok = KruzSupabaseClient.accessToken
                                if (!isRobolectric) {
                                    scope.launch { KruzSupabaseClient.unregisterPushTokenForUser(ctx, outUid, outTok) }
                                }
                                KruzSupabaseClient.signOut(ctx)
                                resetAccountState()
                                posts = emptyList()
                                threads = emptyList()
                                reels = emptyList()
                                stories = emptyList()
                                marketAssets = emptyList()
                                walletTxs = emptyList()
                                selfHandle = ""
                                userName = ""
                                settingsInitialSection = null
                                activeSheet = null
                                showProfile = false
                                authStage = "welcome"
                            },
                            onToast = { showToast(it) },
                            onClose = { settingsInitialSection = null; activeSheet = null },
                        )
                        "notifications" -> NotificationsScreen(
                            notifications = notifications,
                            onMarkAllRead = {
                                notifications = notifications.map { it.copy(read = true) }
                                if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                    scope.launch { KruzSupabaseClient.markNotificationsRead(null) }
                                }
                                showToast("All caught up")
                            },
                            onMarkNotificationsRead = { ids ->
                                val idSet = ids.toSet()
                                notifications = notifications.map { if (it.id in idSet) it.copy(read = true) else it }
                                if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                    scope.launch {
                                        idSet.forEach { KruzSupabaseClient.markNotificationsRead(it) }
                                    }
                                }
                            },
                            onSelectNotification = { n -> openNotificationTarget(n) },
                            onOpenProfile = { handle ->
                                activeSheet = null
                                profileHandle = handle
                                profileInitialTab = 0
                                profileInitialEdit = false
                                profileInitialConnectionsTab = null
                                showProfile = true
                            },
                            onConfirmLoginSession = { sid ->
                                scope.launch {
                                    KruzSupabaseClient.confirmLoginSession(sid)
                                        .onSuccess {
                                            notifications = notifications.map { item ->
                                                val meta = item.metadataJson
                                                if (meta?.optString("session_id") == sid) {
                                                    val nextMeta = org.json.JSONObject(meta.toString())
                                                        .put("verified_by_user", true)
                                                        .put("resolved_status", "verified")
                                                    item.copy(metadataJson = nextMeta)
                                                } else item
                                            }
                                            showToast("Marked as you")
                                        }
                                        .onFailure { showToast(it.message ?: "Could not confirm session") }
                                }
                            },
                            onRevokeLoginSession = { sid ->
                                scope.launch {
                                    KruzSupabaseClient.revokeDeviceSession(sid)
                                        .onSuccess {
                                            notifications = notifications.map { item ->
                                                val meta = item.metadataJson
                                                if (meta?.optString("session_id") == sid) {
                                                    val nextMeta = org.json.JSONObject(meta.toString())
                                                        .put("resolved_status", "revoked")
                                                    item.copy(metadataJson = nextMeta)
                                                } else item
                                            }
                                            showToast("Device signed out")
                                        }
                                        .onFailure { showToast(it.message ?: "Could not sign out device") }
                                }
                            },
                            onOpenDevicesSettings = {
                                settingsInitialSection = "devices"
                                activeSheet = "settings"
                            },
                            onOpenSettings = {
                                settingsInitialSection = "notifications"
                                activeSheet = "settings"
                            },
                            onBack = { activeSheet = null },
                        )
                    }
                            }
                        }
                    }
                    renderActiveSheets()
                    editTarget?.let { target ->
                        com.kruz.app.ui.components.KruzEditContentSheet(
                            target = target,
                            onSaved = { res ->
                                when (res.kind) {
                                    "pulse" -> posts = posts.map { item ->
                                        if (item.id == res.id) {
                                            item.copy(
                                                body = res.body,
                                                mediaItems = res.mediaItems,
                                                linkPreview = res.linkPreview,
                                                editedAt = res.editedAt ?: "now",
                                                editCount = res.editCount,
                                            )
                                        } else item
                                    }
                                    "squad" -> threads = threads.map { item ->
                                        if (item.id == res.id) {
                                            item.copy(
                                                title = res.title ?: item.title,
                                                body = res.body,
                                                flair = res.flair ?: item.flair,
                                                mediaItems = res.mediaItems,
                                                linkPreview = res.linkPreview,
                                                editedAt = res.editedAt ?: "now",
                                                editCount = res.editCount,
                                            )
                                        } else item
                                    }
                                    "reel" -> reels = reels.map { item ->
                                        if (item.id == res.id) {
                                            val nextVid = res.mediaItems.firstOrNull { it.isVideo }?.url
                                            item.copy(
                                                caption = res.body,
                                                soundTitle = res.soundTitle ?: item.soundTitle,
                                                videoUrl = nextVid ?: item.videoUrl,
                                                editedAt = res.editedAt ?: "now",
                                                editCount = res.editCount,
                                            )
                                        } else item
                                    }
                                }
                            },
                            onClose = { editTarget = null },
                            onToast = { showToast(it) },
                        )
                    }
                    editHistoryTarget?.let { (kind, id, title) ->
                        com.kruz.app.ui.components.KruzEditHistorySheet(
                            kind = kind,
                            id = id,
                            title = title,
                            onOpenProfile = { handle ->
                                editHistoryTarget = null
                                profileHandle = handle
                                profileInitialTab = 0
                                showProfile = true
                            },
                            onClose = { editHistoryTarget = null },
                        )
                    }
                    com.kruz.app.ui.components.KruzMonetizationOverlays(
                        tipTarget = tipTarget,
                        subTarget = subTarget,
                        chatSendTarget = chatSendTarget,
                        showPinSheet = rootShowPinSheet,
                        availableKobo = monetizationStatus?.availableKobo ?: 0L,
                        hasPin = monetizationStatus?.hasPin ?: false,
                        onDismissTip = { tipTarget = null },
                        onDismissSub = { subTarget = null },
                        onDismissChatSend = { chatSendTarget = null },
                        onDismissPin = { rootShowPinSheet = false },
                        onNeedPin = { rootShowPinSheet = true },
                        onRefreshMonetization = {
                            if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                scope.launch {
                                    KruzSupabaseClient.fetchMonetizationStatus().onSuccess {
                                        monetizationStatus = parseMonetizationStatusJson(it)
                                    }
                                }
                            }
                        },
                        onChatSendSuccess = { cid ->
                            if (!isRobolectric && KruzSupabaseClient.isSignedIn && !cid.isNullOrBlank()) {
                                scope.launch {
                                    runCatching {
                                        val myUid = KruzSupabaseClient.currentUserId
                                        val latestMsgs = KruzSupabaseClient.fetchTable("messages", "conversation_id=eq.$cid&order=created_at.desc&limit=5")
                                        val newest = latestMsgs.optJSONObject(0) ?: return@runCatching
                                        val mid = newest.optString("id")
                                        if (mid.isBlank()) return@runCatching
                                        val msgItem = ChatMessageItem(
                                            id = mid,
                                            sender = if (newest.optString("sender_id") == myUid) "me" else "them",
                                            text = newest.optString("body"),
                                            time = newest.optString("created_at").take(16).substringAfter("T", "now"),
                                            attachment = parseChatAttachment(newest.optJSONObject("attachment")),
                                            status = newest.optString("status", "sent"),
                                        )
                                        chats = chats.map { t ->
                                            if (t.id != cid || t.messages.any { it.id == mid }) t
                                            else t.copy(
                                                subtitle = com.kruz.app.push.KruzNotificationHelper.sanitizeForInAppDisplay(msgItem.text).ifBlank { t.subtitle },
                                                lastTime = "now", lastActivityAtMs = System.currentTimeMillis(),
                                                messages = t.messages + msgItem,
                                            )
                                        }
                                    }
                                }
                            }
                        },
                        onToast = ::showToast,
                    )
                    if (com.kruz.app.update.KruzAppUpdater.isSupported && showUpdateSheet) {
                        com.kruz.app.ui.components.KruzAppUpdateSheet(
                            state = appUpdateState,
                            onStartDownload = { info ->
                                scope.launch {
                                    appUpdateState = com.kruz.app.update.KruzUpdateState.Downloading(info, 0f, 0L, -1L)
                                    val dl = com.kruz.app.update.KruzAppUpdater.downloadUpdate(
                                        context = ctx,
                                        info = info,
                                        onProgress = {},
                                        onBytesProgress = { prog, dlBytes, totalBytes ->
                                            appUpdateState = com.kruz.app.update.KruzUpdateState.Downloading(info, prog, dlBytes, totalBytes)
                                        },
                                    )
                                    dl.onSuccess { path ->
                                        if (com.kruz.app.update.KruzAppUpdater.canInstallPackages(ctx)) {
                                            appUpdateState = com.kruz.app.update.KruzUpdateState.ReadyToInstall(info, path)
                                            val ok = com.kruz.app.update.KruzAppUpdater.launchInstaller(ctx, path)
                                            if (!ok) {
                                                appUpdateState = com.kruz.app.update.KruzUpdateState.Error(
                                                    info,
                                                    "Couldn't open the Android installer. Tap \"Download in browser\" below to install directly.",
                                                )
                                            }
                                        } else {
                                            appUpdateState = com.kruz.app.update.KruzUpdateState.NeedsInstallPermission(info, path)
                                        }
                                    }.onFailure { err ->
                                        appUpdateState = com.kruz.app.update.KruzUpdateState.Error(
                                            info,
                                            err.message ?: "Couldn't download the update. Please try again.",
                                        )
                                    }
                                }
                            },
                            onInstallNow = { info, path ->
                                if (com.kruz.app.update.KruzAppUpdater.canInstallPackages(ctx)) {
                                    val ok = com.kruz.app.update.KruzAppUpdater.launchInstaller(ctx, path)
                                    if (!ok) {
                                        appUpdateState = com.kruz.app.update.KruzUpdateState.Error(
                                            info,
                                            "Couldn't open the Android installer. Tap \"Download in browser\" below to install directly.",
                                        )
                                    }
                                } else {
                                    appUpdateState = com.kruz.app.update.KruzUpdateState.NeedsInstallPermission(info, path)
                                }
                            },
                            onOpenPermissionSettings = {
                                com.kruz.app.update.KruzAppUpdater.openInstallPermissionSettings(ctx)
                            },
                            onOpenInBrowser = { info ->
                                if (!com.kruz.app.update.KruzAppUpdater.openDownloadInBrowser(ctx, info.downloadUrl)) {
                                    showToast("Couldn't open browser")
                                }
                            },
                            onDismiss = { info ->
                                if (info != null && !info.mandatory) {
                                    com.kruz.app.update.KruzAppUpdater.dismissVersion(ctx, info.versionCode)
                                }
                                showUpdateSheet = false
                            },
                        )
                    }

                    val renderModalsAndSync: @Composable BoxScope.() -> Unit = {
                    if (showCampusPicker) {
                        CampusPickerSheet(
                            campuses = KruzConfig.campusDirectory,
                            activeCampus = campus,
                            onSelect = { code ->
                                val prevCampus = campus
                                campus = code
                                propagateSelfProfile(nextCampus = code)
                                showToast("Switched campus to $code")
                                if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                    scope.launch {
                                        val ok = KruzSupabaseClient.updateProfile(org.json.JSONObject().put("campus", code))
                                        if (!ok) {
                                            campus = prevCampus
                                            propagateSelfProfile(nextCampus = prevCampus)
                                            showToast("Could not switch school (limit: 1x per 14 days)")
                                        }
                                    }
                                }
                            },
                            onClose = { showCampusPicker = false },
                        )
                    }

                    LaunchedEffect(repostSheetPulse) { if (repostSheetPulse != null) lastRepostPulse = repostSheetPulse }
                    LaunchedEffect(repostSheetSquad) { if (repostSheetSquad != null) lastRepostSquad = repostSheetSquad }
                    LaunchedEffect(shareSheetPulseId) { if (shareSheetPulseId != null) lastShareSheetPulseId = shareSheetPulseId }
                    LaunchedEffect(shareSheetSquadId) { if (shareSheetSquadId != null) lastShareSheetSquadId = shareSheetSquadId }
                    LaunchedEffect(shareSheetReelId) { if (shareSheetReelId != null) lastShareSheetReelId = shareSheetReelId }
                    LaunchedEffect(crosspostPickerSquad) { if (crosspostPickerSquad != null) lastCrosspostPickerSquad = crosspostPickerSquad }

                    AnimatedVisibility(
                        visible = repostSheetPulse != null,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(110)),
                    ) {
                        val target = repostSheetPulse ?: lastRepostPulse
                        if (target != null) {
                            RepostActionSheet(
                                reposted = target.reposted,
                                panelModifier = Modifier.animateEnterExit(
                                    enter = slideInVertically(tween(220)) { it / 2 },
                                    exit = slideOutVertically(tween(140)) { it / 2 },
                                ),
                                onRepost = {
                                    val was = target.reposted
                                    val nowRep = !was
                                    posts = posts.map { if (it.id == target.id) it.copy(reposted = nowRep, reposts = (it.reposts + if (nowRep) 1 else -1).coerceAtLeast(0)) else it }
                                    if (KruzSupabaseClient.isSignedIn) {
                                        scope.launch { KruzSupabaseClient.togglePostEngagement(target.id, "repost", nowRep) }
                                    }
                                    showToast(if (was) "Removed repost" else "Reposted")
                                    repostSheetPulse = null
                                },
                                onQuote = {
                                    repostSheetPulse = null
                                    quotedPostForCompose = target
                                    composeInitialMode = "Post"
                                    showCompose = true
                                },
                                onDismiss = { repostSheetPulse = null },
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = repostSheetSquad != null,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(110)),
                    ) {
                        val sqTarget = repostSheetSquad ?: lastRepostSquad
                        if (sqTarget != null) {
                            RepostActionSheet(
                                reposted = sqTarget.reposted,
                                panelModifier = Modifier.animateEnterExit(
                                    enter = slideInVertically(tween(220)) { it / 2 },
                                    exit = slideOutVertically(tween(140)) { it / 2 },
                                ),
                                onRepost = {
                                    val was = sqTarget.reposted
                                    val nowRep = !was
                                    threads = threads.map { if (it.id == sqTarget.id) it.copy(reposted = nowRep, reposts = (it.reposts + if (nowRep) 1 else -1).coerceAtLeast(0)) else it }
                                    if (KruzSupabaseClient.isSignedIn) {
                                        scope.launch { KruzSupabaseClient.togglePostEngagement(sqTarget.id, "repost", nowRep) }
                                    }
                                    showToast(if (was) "Removed repost" else "Reposted ${sqTarget.community}")
                                    repostSheetSquad = null
                                },
                                onQuote = {
                                    repostSheetSquad = null
                                    quotedPostForCompose = PulsePostItem(
                                        id = sqTarget.id,
                                        authorName = sqTarget.community,
                                        handle = sqTarget.author.replace(" ", "_").lowercase(),
                                        campus = sqTarget.campus,
                                        initials = sqTarget.communityMono,
                                        accentHex = sqTarget.communityBg,
                                        avatarRes = sqTarget.communityAvatarRes,
                                        avatarUrl = if (sqTarget.anonymousMask) null else (sqTarget.authorAvatarUrl ?: sqTarget.communityAvatarUrl),
                                        isSquareAvatar = !sqTarget.anonymousMask && sqTarget.authorIsSquare,
                                        verified = !sqTarget.anonymousMask && sqTarget.authorVerified,
                                        isGov = !sqTarget.anonymousMask && sqTarget.authorIsGov,
                                        affiliatedOrg = if (sqTarget.anonymousMask) null else sqTarget.affiliatedOrg,
                                        affiliatedOrgAvatarUrl = if (sqTarget.anonymousMask) null else sqTarget.affiliatedOrgAvatarUrl,
                                        timeAgo = sqTarget.timeAgo,
                                        timestampFull = sqTarget.timeAgo,
                                        body = listOf(sqTarget.title, sqTarget.body).filter { it.isNotBlank() }.joinToString("\n"),
                                        imageRes = sqTarget.imageRes,
                                        mediaItems = sqTarget.mediaItems,
                                        views = sqTarget.score * 14,
                                        likes = sqTarget.score,
                                        reposts = sqTarget.reposts,
                                    )
                                    composeInitialMode = "Post"
                                    showCompose = true
                                },
                                onDismiss = { repostSheetSquad = null },
                            )
                        }
                    }

                    val shareFriends = remember(chats) {
                        val seen = mutableSetOf<String>()
                        chats.filter { it.type != "group" && !it.peerHandle.isNullOrBlank() }.mapNotNull { ch ->
                            val h = ch.peerHandle.orEmpty().removePrefix("@")
                            if (!seen.add(h.lowercase())) null
                            else KruzShareFriend(
                                userId = ch.peerUserId.orEmpty(),
                                name = ch.name,
                                handle = h,
                                initials = ch.initials.ifBlank { ch.name.take(2).uppercase() },
                                colorHex = ch.accentHex,
                                avatarUrl = ch.avatarUrl,
                                isSquare = ch.isSquareAvatar,
                                verified = ch.verified,
                                isOrg = ch.isSquareAvatar,
                                isGov = ch.isGov,
                                conversationId = ch.id.takeIf { it.length == 36 },
                            )
                        }
                    }
                    val sendSharedItemToFriend: (KruzShareFriend, ChatAttachment, String) -> Unit = { friend, attachment, label ->
                        val localMsg = ChatMessageItem(
                            id = "m-sh-${System.currentTimeMillis()}",
                            sender = "me",
                            senderName = userName,
                            text = "",
                            time = "now",
                            mediaUrl = attachment.mediaUrl,
                            mediaType = "post",
                            attachment = attachment,
                            status = "sent",
                        )
                        val existingConv = chats.find {
                            (!friend.conversationId.isNullOrBlank() && it.id == friend.conversationId) ||
                                (it.type != "group" && it.peerHandle.orEmpty().removePrefix("@").equals(friend.handle.removePrefix("@"), ignoreCase = true))
                        }
                        if (existingConv != null) {
                            chats = chats.map {
                                if (it.id == existingConv.id) it.copy(
                                    messages = it.messages + localMsg,
                                    subtitle = "Shared a $label",
                                    lastTime = "now", lastActivityAtMs = System.currentTimeMillis(),
                                ) else it
                            }
                        }
                        if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                            scope.launch {
                                val resolvedUid = friend.userId.takeIf { it.length == 36 }
                                    ?: KruzSupabaseClient.fetchProfileByHandle(friend.handle)?.optString("id")?.takeIf { it.length == 36 }
                                val cid = existingConv?.id?.takeIf { it.length == 36 }
                                    ?: friend.conversationId?.takeIf { it.length == 36 }
                                    ?: resolvedUid?.let { KruzSupabaseClient.startOrGetDm(it).getOrNull()?.takeIf { id -> id.length == 36 } }
                                if (cid != null) {
                                    KruzSupabaseClient.sendMessage(
                                        conversationId = cid,
                                        body = "",
                                        mediaUrl = attachment.mediaUrl,
                                        mediaType = "post",
                                        attachment = chatAttachmentToJson(attachment),
                                    )
                                }
                            }
                        }
                        showToast("Sent $label to @${friend.handle}")
                    }

                    AnimatedVisibility(
                        visible = shareSheetPulseId != null,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(110)),
                    ) {
                        val spPulse = posts.find { it.id == (shareSheetPulseId ?: lastShareSheetPulseId) }
                        if (spPulse != null) {
                            val pulseDownloadItems = spPulse.mediaItems.mapNotNull { m ->
                                val u = m.url?.trim()?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
                                if (u != null) (u to m.isVideo) else null
                            }
                            KruzShareSheet(
                                mode = "x",
                                title = "Share post",
                                shareUrl = com.kruz.app.util.KruzShareHelper.postUrl(spPulse.id),
                                shareTitle = "${spPulse.authorName} (@${spPulse.handle}) on Kruz",
                                shareText = spPulse.body.take(140),
                                friends = shareFriends,
                                reposted = spPulse.reposted,
                                bookmarked = spPulse.bookmarked,
                                downloadLabel = when {
                                    pulseDownloadItems.size > 1 -> "Save all (${pulseDownloadItems.size})"
                                    pulseDownloadItems.firstOrNull()?.second == true -> "Save video"
                                    pulseDownloadItems.isNotEmpty() -> "Save photo"
                                    else -> null
                                },
                                onDownloadMedia = if (pulseDownloadItems.isNotEmpty()) {
                                    {
                                        showToast(if (pulseDownloadItems.size > 1) "Saving ${pulseDownloadItems.size} items..." else if (pulseDownloadItems[0].second) "Saving video..." else "Saving photo...")
                                        scope.launch {
                                            com.kruz.app.util.KruzMediaDownloader.saveMediaBatch(ctx, pulseDownloadItems, spPulse.handle)
                                                .onSuccess { showToast(it) }
                                                .onFailure { showToast(it.message ?: "Could not save media") }
                                        }
                                    }
                                } else null,
                                panelModifier = Modifier.animateEnterExit(
                                    enter = slideInVertically(tween(220)) { it / 2 },
                                    exit = slideOutVertically(tween(140)) { it / 2 },
                                ),
                                onToggleRepost = {
                                    val nowRep = !spPulse.reposted
                                    posts = posts.map { if (it.id == spPulse.id) it.copy(reposted = nowRep, reposts = (it.reposts + if (nowRep) 1 else -1).coerceAtLeast(0)) else it }
                                    if (KruzSupabaseClient.isSignedIn) {
                                        scope.launch { KruzSupabaseClient.togglePostEngagement(spPulse.id, "repost", nowRep) }
                                    }
                                    showToast(if (spPulse.reposted) "Removed repost" else "Reposted")
                                },
                                onToggleBookmark = {
                                    val nowSaved = !spPulse.bookmarked
                                    posts = posts.map { if (it.id == spPulse.id) it.copy(bookmarked = nowSaved) else it }
                                    if (KruzSupabaseClient.isSignedIn) {
                                        scope.launch { KruzSupabaseClient.togglePostEngagement(spPulse.id, "bookmark", nowSaved) }
                                    }
                                    showToast(if (spPulse.bookmarked) "Removed from Bookmarks" else "Added to Bookmarks")
                                },
                                onAddToStory = {
                                    val firstM = spPulse.mediaItems.firstOrNull()
                                    storySharedPostForComposer = StorySharedPostData(
                                        postId = spPulse.id,
                                        postKind = "pulse",
                                        authorName = spPulse.authorName,
                                        authorHandle = spPulse.handle,
                                        authorAvatarUrl = spPulse.avatarUrl,
                                        authorIsSquare = spPulse.isSquareAvatar,
                                        authorVerified = spPulse.verified,
                                        authorIsGov = spPulse.isGov,
                                        authorAffiliatedOrg = spPulse.affiliatedOrg,
                                        authorAffiliatedOrgAvatarUrl = spPulse.affiliatedOrgAvatarUrl,
                                        body = spPulse.body.take(240),
                                        mediaUrl = firstM?.url,
                                        thumbnailUrl = firstM?.thumbnailUrl,
                                        isVideo = firstM?.isVideo == true,
                                    )
                                    showStoryComposer = true
                                },
                                onSecondaryAction = {
                                    quotedPostForCompose = spPulse
                                    composeInitialMode = "Post"
                                    showCompose = true
                                },
                                onSendToFriend = { friend ->
                                    val firstM = spPulse.mediaItems.firstOrNull()
                                    sendSharedItemToFriend(
                                        friend,
                                        ChatAttachment(
                                            kind = "post",
                                            postId = spPulse.id,
                                            postKind = "pulse",
                                            authorName = spPulse.authorName,
                                            authorHandle = spPulse.handle,
                                            authorAvatarUrl = spPulse.avatarUrl,
                                            authorIsSquare = spPulse.isSquareAvatar,
                                            authorVerified = spPulse.verified,
                                            authorIsGov = spPulse.isGov,
                                            authorAffiliatedOrg = spPulse.affiliatedOrg,
                                            authorAffiliatedOrgAvatarUrl = spPulse.affiliatedOrgAvatarUrl,
                                            body = spPulse.body.take(220),
                                            mediaUrl = firstM?.url,
                                            isVideo = firstM?.isVideo == true,
                                        ),
                                        "post",
                                    )
                                },
                                onToast = ::showToast,
                                onDismiss = { shareSheetPulseId = null },
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = shareSheetSquadId != null,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(110)),
                    ) {
                        val spSquad = threads.find { it.id == (shareSheetSquadId ?: lastShareSheetSquadId) }
                        if (spSquad != null) {
                            val isCrossposted = spSquad.crosspostedTo != null || spSquad.crosspostSourceId != null
                            val squadDownloadItems = spSquad.mediaItems.mapNotNull { m ->
                                val u = m.url?.trim()?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
                                if (u != null) (u to m.isVideo) else null
                            }
                            KruzShareSheet(
                                mode = "reddit",
                                title = "Share thread",
                                shareUrl = com.kruz.app.util.KruzShareHelper.postUrl(spSquad.id),
                                shareTitle = "${spSquad.title} (${spSquad.community}) on Kruz",
                                shareText = spSquad.body.take(140),
                                reposted = spSquad.reposted,
                                bookmarked = spSquad.bookmarked,
                                crossposted = isCrossposted,
                                downloadLabel = when {
                                    squadDownloadItems.size > 1 -> "Save all (${squadDownloadItems.size})"
                                    squadDownloadItems.firstOrNull()?.second == true -> "Save video"
                                    squadDownloadItems.isNotEmpty() -> "Save photo"
                                    else -> null
                                },
                                onDownloadMedia = if (squadDownloadItems.isNotEmpty()) {
                                    {
                                        showToast(if (squadDownloadItems.size > 1) "Saving ${squadDownloadItems.size} items..." else if (squadDownloadItems[0].second) "Saving video..." else "Saving photo...")
                                        scope.launch {
                                            com.kruz.app.util.KruzMediaDownloader.saveMediaBatch(ctx, squadDownloadItems, spSquad.author.removePrefix("u/"))
                                                .onSuccess { showToast(it) }
                                                .onFailure { showToast(it.message ?: "Could not save media") }
                                        }
                                    }
                                } else null,
                                friends = shareFriends,
                                panelModifier = Modifier.animateEnterExit(
                                    enter = slideInVertically(tween(220)) { it / 2 },
                                    exit = slideOutVertically(tween(140)) { it / 2 },
                                ),
                                onToggleRepost = {
                                    val nowRep = !spSquad.reposted
                                    threads = threads.map { if (it.id == spSquad.id) it.copy(reposted = nowRep, reposts = (it.reposts + if (nowRep) 1 else -1).coerceAtLeast(0)) else it }
                                    if (KruzSupabaseClient.isSignedIn) {
                                        scope.launch { KruzSupabaseClient.togglePostEngagement(spSquad.id, "repost", nowRep) }
                                    }
                                    showToast(if (spSquad.reposted) "Removed repost" else "Reposted thread")
                                },
                                onToggleBookmark = {
                                    val nowSaved = !spSquad.bookmarked
                                    threads = threads.map { if (it.id == spSquad.id) it.copy(bookmarked = nowSaved) else it }
                                    if (KruzSupabaseClient.isSignedIn) {
                                        scope.launch { KruzSupabaseClient.togglePostEngagement(spSquad.id, "bookmark", nowSaved) }
                                    }
                                    showToast(if (spSquad.bookmarked) "Removed from Bookmarks" else "Added to Bookmarks")
                                },
                                onAddToStory = {
                                    val firstM = spSquad.mediaItems.firstOrNull()
                                    storySharedPostForComposer = StorySharedPostData(
                                        postId = spSquad.id,
                                        postKind = "squad",
                                        authorName = if (spSquad.anonymousMask) "Anonymous" else spSquad.author,
                                        authorHandle = if (spSquad.anonymousMask) "" else spSquad.author.removePrefix("u/"),
                                        authorAvatarUrl = if (spSquad.anonymousMask) null else spSquad.authorAvatarUrl,
                                        authorIsSquare = !spSquad.anonymousMask && spSquad.authorIsSquare,
                                        authorVerified = !spSquad.anonymousMask && spSquad.authorVerified,
                                        authorIsGov = !spSquad.anonymousMask && spSquad.authorIsGov,
                                        authorAffiliatedOrg = if (spSquad.anonymousMask) null else spSquad.affiliatedOrg,
                                        authorAffiliatedOrgAvatarUrl = if (spSquad.anonymousMask) null else spSquad.affiliatedOrgAvatarUrl,
                                        community = spSquad.community,
                                        title = spSquad.title,
                                        body = spSquad.body.take(220),
                                        mediaUrl = firstM?.url,
                                        thumbnailUrl = firstM?.thumbnailUrl,
                                        isVideo = firstM?.isVideo == true,
                                    )
                                    showStoryComposer = true
                                },
                                onToggleCrosspost = {
                                    if (isCrossposted) {
                                        handleUncrosspostSquad(spSquad)
                                    } else {
                                        crosspostPickerSquad = spSquad
                                    }
                                },
                                onSendToFriend = { friend ->
                                    val firstM = spSquad.mediaItems.firstOrNull()
                                    sendSharedItemToFriend(
                                        friend,
                                        ChatAttachment(
                                            kind = "post",
                                            postId = spSquad.id,
                                            postKind = "squad",
                                            authorName = if (spSquad.anonymousMask) "Anonymous" else spSquad.author,
                                            authorHandle = if (spSquad.anonymousMask) "" else spSquad.author.removePrefix("u/"),
                                            authorAvatarUrl = if (spSquad.anonymousMask) null else spSquad.authorAvatarUrl,
                                            authorIsSquare = !spSquad.anonymousMask && spSquad.authorIsSquare,
                                            authorVerified = !spSquad.anonymousMask && spSquad.authorVerified,
                                            authorIsGov = !spSquad.anonymousMask && spSquad.authorIsGov,
                                            authorAffiliatedOrg = if (spSquad.anonymousMask) null else spSquad.affiliatedOrg,
                                            authorAffiliatedOrgAvatarUrl = if (spSquad.anonymousMask) null else spSquad.affiliatedOrgAvatarUrl,
                                            body = "${spSquad.title}\n${spSquad.body}".trim().take(220),
                                            mediaUrl = firstM?.url,
                                            isVideo = firstM?.isVideo == true,
                                        ),
                                        "thread",
                                    )
                                },
                                onToast = ::showToast,
                                onDismiss = { shareSheetSquadId = null },
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = crosspostPickerSquad != null,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(110)),
                    ) {
                        val cpSquad = crosspostPickerSquad ?: lastCrosspostPickerSquad
                        if (cpSquad != null) {
                            KruzCrosspostPickerSheet(
                                sourceCommunity = cpSquad.community,
                                postTitle = cpSquad.title,
                                communities = communities,
                                panelModifier = Modifier.animateEnterExit(
                                    enter = slideInVertically(tween(220)) { it / 2 },
                                    exit = slideOutVertically(tween(140)) { it / 2 },
                                ),
                                onSelectCommunity = { targetComm, mono, bgHex, avatarRes ->
                                    handleCrosspostSquad(cpSquad, targetComm, mono, bgHex, avatarRes)
                                },
                                onDismiss = { crosspostPickerSquad = null },
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = shareSheetReelId != null,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(110)),
                    ) {
                        val spReel = reels.find { it.id == (shareSheetReelId ?: lastShareSheetReelId) }
                        if (spReel != null) {
                            val isRep = repostedReelNotes.containsKey(spReel.id)
                            val isMyReel = selfHandle.isNotBlank() && spReel.creatorHandle.equals(selfHandle, ignoreCase = true)
                            val reelDownloadUrl = (spReel.videoUrl ?: spReel.posterUrl)?.trim()?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
                            val reelDownloadIsVideo = !spReel.videoUrl.isNullOrBlank()
                            KruzShareSheet(
                                mode = "tiktok",
                                title = "Send to",
                                shareUrl = com.kruz.app.util.KruzShareHelper.postUrl(spReel.id),
                                shareTitle = "@${spReel.creatorHandle} on Kruz Reels",
                                shareText = spReel.caption.take(140),
                                friends = shareFriends,
                                reposted = isRep,
                                bookmarked = spReel.bookmarked,
                                downloadLabel = if (reelDownloadIsVideo) "Save video" else "Save photo",
                                onDownloadMedia = if (reelDownloadUrl != null) {
                                    {
                                        showToast(if (reelDownloadIsVideo) "Saving video..." else "Saving photo...")
                                        scope.launch {
                                            com.kruz.app.util.KruzMediaDownloader.saveMediaToDevice(ctx, reelDownloadUrl, reelDownloadIsVideo, spReel.creatorHandle)
                                                .onSuccess { showToast(it) }
                                                .onFailure { showToast(it.message ?: "Could not save video") }
                                        }
                                    }
                                } else null,
                                canDelete = isMyReel,
                                onDelete = { deletePostEverywhere(spReel.id) },
                                panelModifier = Modifier.animateEnterExit(
                                    enter = slideInVertically(tween(220)) { it / 2 },
                                    exit = slideOutVertically(tween(140)) { it / 2 },
                                ),
                                onToggleRepost = {
                                    if (isRep) {
                                        setReelRepostState(spReel.id, active = false)
                                        showToast("Removed repost")
                                    } else {
                                        setReelRepostState(spReel.id, active = true, openNoteSheetOnRepost = true)
                                    }
                                },
                                onToggleBookmark = {
                                    val nowSaved = !spReel.bookmarked
                                    reels = reels.map { if (it.id == spReel.id) it.copy(bookmarked = nowSaved) else it }
                                    if (KruzSupabaseClient.isSignedIn) {
                                        scope.launch { KruzSupabaseClient.togglePostEngagement(spReel.id, "bookmark", nowSaved) }
                                    }
                                    showToast(if (spReel.bookmarked) "Removed from Bookmarks" else "Added to Bookmarks")
                                },
                                onAddToStory = {
                                    storySharedPostForComposer = StorySharedPostData(
                                        postId = spReel.id,
                                        postKind = "reel",
                                        authorName = spReel.creatorName.ifBlank { "@${spReel.creatorHandle}" },
                                        authorHandle = spReel.creatorHandle,
                                        authorAvatarUrl = spReel.creatorAvatarUrl,
                                        authorIsSquare = spReel.creatorIsOrg && spReel.creatorIsSquare,
                                        authorVerified = spReel.creatorVerified,
                                        authorIsGov = spReel.creatorIsGov,
                                        authorAffiliatedOrg = spReel.affiliatedOrg,
                                        authorAffiliatedOrgAvatarUrl = spReel.affiliatedOrgAvatarUrl,
                                        body = spReel.caption.take(220),
                                        mediaUrl = spReel.videoUrl ?: spReel.posterUrl,
                                        thumbnailUrl = spReel.thumbnailUrl ?: spReel.posterUrl,
                                        isVideo = true,
                                    )
                                    showStoryComposer = true
                                },
                                onSendToFriend = { friend ->
                                    sendSharedItemToFriend(
                                        friend,
                                        ChatAttachment(
                                            kind = "post",
                                            postId = spReel.id,
                                            postKind = "reel",
                                            authorName = spReel.creatorName.ifBlank { "@${spReel.creatorHandle}" },
                                            authorHandle = spReel.creatorHandle,
                                            authorAvatarUrl = spReel.creatorAvatarUrl,
                                            authorIsSquare = spReel.creatorIsOrg && spReel.creatorIsSquare,
                                            authorVerified = spReel.creatorVerified,
                                            authorIsGov = spReel.creatorIsGov,
                                            authorAffiliatedOrg = spReel.affiliatedOrg,
                                            authorAffiliatedOrgAvatarUrl = spReel.affiliatedOrgAvatarUrl,
                                            body = spReel.caption.take(220),
                                            mediaUrl = spReel.thumbnailUrl ?: spReel.posterUrl ?: spReel.videoUrl,
                                            isVideo = true,
                                        ),
                                        "reel",
                                    )
                                },
                                onToast = ::showToast,
                                onDismiss = { shareSheetReelId = null },
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = shareSheetComment != null,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(110)),
                    ) {
                        val sc = shareSheetComment
                        if (sc != null) {
                            KruzShareSheet(
                                mode = "comment",
                                title = "Share comment",
                                shareUrl = com.kruz.app.util.KruzShareHelper.postUrl(sc.parentPostId),
                                shareTitle = "@${sc.authorHandle} on Kruz",
                                shareText = sc.body,
                                friends = shareFriends,
                                onSendToFriend = { friend ->
                                    sendSharedItemToFriend(
                                        friend,
                                        ChatAttachment(
                                            kind = "post",
                                            postId = sc.parentPostId,
                                            postKind = sc.parentPostKind,
                                            authorName = sc.authorName,
                                            authorHandle = sc.authorHandle,
                                            authorAvatarUrl = sc.authorAvatarUrl,
                                            authorIsSquare = sc.authorIsSquare,
                                            authorVerified = sc.authorVerified,
                                            authorIsGov = sc.authorIsGov,
                                            authorAffiliatedOrg = sc.authorAffiliatedOrg,
                                            authorAffiliatedOrgAvatarUrl = sc.authorAffiliatedOrgAvatarUrl,
                                            body = "\"${sc.body.take(210)}\"",
                                        ),
                                        "comment",
                                    )
                                },
                                onToast = ::showToast,
                                onDismiss = { shareSheetComment = null },
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = repostNoteReelId != null,
                        enter = fadeIn() + slideInVertically { it },
                        exit = fadeOut(tween(80)),
                    ) {
                        val noteReel = reels.find { it.id == repostNoteReelId }
                        if (noteReel != null) {
                            ReelRepostNoteSheet(
                                creatorHandle = noteReel.creatorHandle,
                                initialNote = repostedReelNotes[noteReel.id].orEmpty(),
                                userAvatarRes = userAvatarRes,
                                onSaveNote = { text ->
                                    repostNoteReelId = null
                                    setReelRepostState(noteReel.id, active = true, note = text)
                                    showToast(if (text.isBlank()) "Reposted to followers" else "Repost note saved")
                                },
                                onRemoveRepost = {
                                    repostNoteReelId = null
                                    setReelRepostState(noteReel.id, active = false)
                                    showToast("Removed repost")
                                },
                                onDismiss = { repostNoteReelId = null },
                            )
                        }
                    }

                    val openMarketAsset = marketAssets.find { it.id == openMarketAssetId }
                    if (openMarketAsset != null) {
                        val rawMarketPid = openMarketAsset.id.removePrefix("pm-")
                        val marketPulsePost = remember(rawMarketPid, posts) { findThreadRootForPost(posts, rawMarketPid) }
                        val marketSquadPost = remember(rawMarketPid, threads) { threads.firstOrNull { it.id == rawMarketPid } }
                        val marketReelItem = remember(rawMarketPid, reels) { reels.firstOrNull { it.id == rawMarketPid } }
                        PostMarketSheet(
                            asset = openMarketAsset,
                            kzBalance = kzBalance,
                            pulsePost = marketPulsePost,
                            squadPost = marketSquadPost,
                            reelItem = marketReelItem,
                            communities = communities,
                            currentUserHandle = selfHandle,
                            onOpenPost = { pid, kind ->
                                openMarketAssetId = null
                                openContentTarget(pid, null, kind ?: openMarketAsset.postKind, null)
                            },
                            onTradeMarket = ::handleTradeMarket,
                            onSendTraderChat = ::handleSendTraderChat,
                            onClose = { openMarketAssetId = null },
                            onToast = ::showToast,
                        )
                    }

                    if (rootCommunityEditorMode != null) {
                        KruzOverlayContainer {
                        val editing = rootEditingCommunity
                        Box(modifier = Modifier.fillMaxSize().background(palette.bgCanvas)) {
                            KruzEntityEditorScreen(
                                modeTitle = if (editing != null) "Edit community" else "Create community",
                                ctaLabel = if (editing != null) "Save" else "Create",
                                isCommunity = true,
                                isEdit = editing != null,
                                initialName = editing?.name ?: "",
                                initialSlug = editing?.slug ?: "",
                                initialDescription = editing?.description ?: "",
                                initialRules = editing?.rules ?: emptyList(),
                                initialAvatarUrl = editing?.avatarUrl,
                                initialBannerUrl = editing?.bannerUrl,
                                initialToggleValue = editing?.isPrivate ?: false,
                                initialCampus = editing?.campus ?: rootCommunityCampus,
                                onPickCampusClick = { showRootCommCampusPicker = true },
                                onCancel = {
                                    rootCommunityEditorMode = null
                                    rootEditingCommunity = null
                                },
                                onSubmit = { form ->
                                    val wasEdit = editing
                                    rootCommunityEditorMode = null
                                    rootEditingCommunity = null
                                    scope.launch {
                                        val iconUrl = form.avatarBytes?.let { KruzSupabaseClient.uploadMedia("communities", "icon.jpg", it) }
                                        val bannerUrl = form.bannerBytes?.let { KruzSupabaseClient.uploadMedia("communities", "banner.jpg", it) }
                                        if (!KruzSupabaseClient.isSignedIn) {
                                            showToast("Sign in to manage communities")
                                            return@launch
                                        }
                                        if (wasEdit != null) {
                                            KruzSupabaseClient.updateCommunity(
                                                slug = wasEdit.slug,
                                                name = form.name,
                                                description = form.description,
                                                iconUrl = iconUrl,
                                                bannerUrl = bannerUrl,
                                                rules = form.rules,
                                                isPrivate = form.isPrivateOrHidden,
                                            ).onSuccess {
                                                communities = communities.map { c ->
                                                    if (c.slug != wasEdit.slug) c
                                                    else c.copy(
                                                        name = form.name,
                                                        description = form.description,
                                                        rules = form.rules,
                                                        isPrivate = form.isPrivateOrHidden,
                                                        avatarUrl = iconUrl ?: c.avatarUrl,
                                                        bannerUrl = bannerUrl ?: c.bannerUrl,
                                                    )
                                                }
                                                showToast("Updated ${wasEdit.slug}")
                                            }.onFailure { err ->
                                                showToast(err.message ?: "Could not update community")
                                            }
                                        } else {
                                            KruzSupabaseClient.createCommunity(
                                                slug = form.slug,
                                                name = form.name,
                                                description = form.description,
                                                campus = form.campus,
                                                accentColor = "#FF4F04",
                                                iconUrl = iconUrl,
                                                bannerUrl = bannerUrl,
                                                rules = form.rules,
                                                isPrivate = form.isPrivateOrHidden,
                                            ).onSuccess {
                                                communities = listOf(
                                                    CommunityItem(
                                                        slug = form.slug,
                                                        name = form.name,
                                                        description = form.description,
                                                        rules = form.rules,
                                                        campus = form.campus,
                                                        accentHex = 0xFFFF4F04,
                                                        avatarUrl = iconUrl,
                                                        bannerUrl = bannerUrl,
                                                        creatorId = KruzSupabaseClient.currentUserId,
                                                        membersCount = 1,
                                                        joined = true,
                                                        isAdmin = true,
                                                        isPrivate = form.isPrivateOrHidden,
                                                    ),
                                                ) + communities
                                                showToast("Created ${form.slug}")
                                            }.onFailure { err ->
                                                showToast(err.message ?: "Could not create community")
                                            }
                                        }
                                    }
                                },
                            )
                            if (showRootCommCampusPicker) {
                                CampusPickerSheet(
                                    campuses = KruzConfig.campusDirectory,
                                    activeCampus = if (rootCommunityCampus == "ALL") "" else rootCommunityCampus,
                                    onSelect = { c ->
                                        rootCommunityCampus = c
                                        showRootCommCampusPicker = false
                                    },
                                    onClose = { showRootCommCampusPicker = false },
                                )
                            }
                        }
                        }
                    }

                    if (showSplashOverlay) {
                        KruzOverlayContainer {
                        KruzSplashOverlay(
                            onFinished = {
                                showSplashOverlay = false
                                showToast("Welcome to Kruz, ${userName.substringBefore(" ")}")
                            },
                        )
                        }
                    }

                    // Fast 3s incoming-call poll while signed in so calls ring immediately on the callee's device
                    LaunchedEffect(activeSheet) {
                        if (activeSheet == "notifications" && !isRobolectric && KruzSupabaseClient.isSignedIn) {
                            runCatching {
                                val nArr = KruzSupabaseClient.fetchNotifications(60)
                                val parsed = parseNotificationRows(nArr)
                                if (parsed.isNotEmpty() || nArr.length() == 0) notifications = parsed
                            }
                        }
                    }

                    LaunchedEffect(authStage, accountSwitchNonce) {
                        if (previewData != null || initialPreviewRoute != null || isRobolectric || authStage != null) return@LaunchedEffect
                        while (true) {
                            kotlinx.coroutines.delay(3000)
                            if (!KruzSupabaseClient.isSignedIn) continue
                            try {
                                val liveCalls = parseCallRecords(KruzSupabaseClient.listMyCalls())
                                if (liveCalls != myCalls) myCalls = liveCalls
                                val ringing = liveCalls.firstOrNull { it.myStatus == "ringing" && it.status != "ended" }
                                if (ringing != null && activeCall == null) {
                                    if (incomingCall?.id != ringing.id || incomingCall?.status != ringing.status) {
                                        incomingCall = ringing
                                    }
                                } else if (ringing == null && incomingCall != null && activeCall == null) {
                                    incomingCall = null
                                }
                            } catch (ce: kotlinx.coroutines.CancellationException) {
                                throw ce
                            } catch (_: Throwable) {
                                // ignore transient network blips
                            }
                        }
                    }

                    // Throttled parallel background sync loop (22s; lightweight while watching Reels so video stays fast!)
                    LaunchedEffect(authStage, accountSwitchNonce) {
                        if (previewData != null || initialPreviewRoute != null || isRobolectric || authStage != null) return@LaunchedEffect
                        while (true) {
                            kotlinx.coroutines.delay(22000)
                            try {
                                val uid = KruzSupabaseClient.currentUserId ?: continue
                                val nextOsNotif = checkOsNotifEnabled(ctx)
                                if (nextOsNotif != osNotifEnabled) osNotifEnabled = nextOsNotif
                                if (activeTab == KruzTab.REELS) {
                                    val nArrLight = KruzSupabaseClient.fetchNotifications(40)
                                    val parsedLight = parseNotificationRows(nArrLight)
                                    if ((parsedLight.isNotEmpty() || nArrLight.length() == 0) && parsedLight != notifications) {
                                        notifications = parsedLight
                                    }
                                    continue
                                }
                                val syncBundle = coroutineScope {
                                    val dProf = async { runCatching { KruzSupabaseClient.fetchTable("profiles", "id=eq.$uid&limit=1") }.getOrDefault(org.json.JSONArray()) }
                                    val dSt = async { runCatching { KruzSupabaseClient.fetchActiveStories() }.getOrDefault(org.json.JSONArray()) }
                                    val dViews = async { runCatching { KruzSupabaseClient.fetchMyStoryViews() }.getOrDefault(org.json.JSONArray()) }
                                    val dComm = async { runCatching { KruzSupabaseClient.fetchCommunities(60) }.getOrDefault(org.json.JSONArray()) }
                                    val dJoin = async { runCatching { KruzSupabaseClient.fetchJoinedCommunitySlugs() }.getOrDefault(emptySet()) }
                                    val dRoles = async { runCatching { KruzSupabaseClient.fetchJoinedCommunityRoles() }.getOrDefault(emptyMap()) }
                                    val dSpaces = async { runCatching { KruzSupabaseClient.fetchSpaces(40) }.getOrDefault(org.json.JSONArray()) }
                                    val dRems = async { runCatching { KruzSupabaseClient.fetchMySpaceReminderIds() }.getOrDefault(emptySet()) }
                                    val dNotifs = async { runCatching { KruzSupabaseClient.fetchNotifications(60) }.getOrDefault(org.json.JSONArray()) }
                                    listOf<Any>(
                                        dProf.await(), dSt.await(), dViews.await(),
                                        dComm.await(), dJoin.await(), dRoles.await(),
                                        dSpaces.await(), dRems.await(), dNotifs.await(),
                                    )
                                }
                                val pArr = syncBundle[0] as org.json.JSONArray
                                val syncStArr = syncBundle[1] as org.json.JSONArray
                                val syncViewsArr = syncBundle[2] as org.json.JSONArray
                                val syncCommArr = syncBundle[3] as org.json.JSONArray
                                @Suppress("UNCHECKED_CAST")
                                val syncJoined = syncBundle[4] as Set<String>
                                @Suppress("UNCHECKED_CAST")
                                val syncRoles = syncBundle[5] as Map<String, String>
                                val syncSpacesArr = syncBundle[6] as org.json.JSONArray
                                @Suppress("UNCHECKED_CAST")
                                val syncSpaceRems = syncBundle[7] as Set<String>
                                val nArr = syncBundle[8] as org.json.JSONArray
                                pArr.optJSONObject(0)?.let { row ->
                                    KruzSupabaseClient.saveCachedProfile(ctx, row)
                                    val nextName = (KruzSupabaseClient.optClean(row, "display_name") ?: userName).take(50)
                                    if (nextName != userName) userName = nextName
                                    val nextHandle = KruzSupabaseClient.optClean(row, "handle") ?: selfHandle
                                    if (nextHandle != selfHandle) selfHandle = nextHandle
                                    val nextAvatar = KruzSupabaseClient.optClean(row, "avatar_url")
                                    if (nextAvatar != userAvatarUrl) userAvatarUrl = nextAvatar
                                    val nextBanner = KruzSupabaseClient.optClean(row, "banner_url")
                                    if (nextBanner != userBannerUrl) userBannerUrl = nextBanner
                                    val nextAffOrg = KruzSupabaseClient.optClean(row, "affiliated_org")
                                    if (nextAffOrg != userAffiliatedOrg) userAffiliatedOrg = nextAffOrg
                                    val nextAffUrl = KruzSupabaseClient.optClean(row, "affiliated_org_avatar_url")
                                    if (nextAffUrl != userAffiliatedOrgAvatarUrl) userAffiliatedOrgAvatarUrl = nextAffUrl
                                    val nextPin = KruzSupabaseClient.optClean(row, "pinned_post_id")
                                    if (nextPin != pinnedPostId) pinnedPostId = nextPin
                                    val tierRaw = KruzSupabaseClient.optClean(row, "account_tier") ?: "free"
                                    val nextTier = SubscriptionTier.values().firstOrNull { it.name.equals(tierRaw, ignoreCase = true) } ?: SubscriptionTier.FREE
                                    if (nextTier != subscriptionTier) subscriptionTier = nextTier
                                    val nextSq = nextTier.isOrg && KruzSupabaseClient.optClean(row, "avatar_shape") == "square"
                                    if (nextSq != isSquareAvatar) isSquareAvatar = nextSq
                                    val nextFollowers = row.optInt("followers_count", followersCount)
                                    if (nextFollowers != followersCount) followersCount = nextFollowers
                                    val nextFollowing = row.optInt("following_count", followingCount)
                                    if (nextFollowing != followingCount) followingCount = nextFollowing
                                    val nextKz = row.optDouble("kz_balance", kzBalance)
                                    if (nextKz != kzBalance) kzBalance = nextKz
                                    val nextLife = row.optDouble("lifetime_earned_kz", lifetimeEarnedKz)
                                    if (nextLife != lifetimeEarnedKz) lifetimeEarnedKz = nextLife
                                    val nextStreak = row.optInt("streak_count", streakCount)
                                    if (nextStreak != streakCount) streakCount = nextStreak
                                    val todayUtcSync = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
                                        timeZone = java.util.TimeZone.getTimeZone("UTC")
                                    }.format(java.util.Date())
                                    val nextClaimed = KruzSupabaseClient.optClean(row, "last_daily_claim_date")?.take(10) == todayUtcSync
                                    if (nextClaimed != claimedToday) claimedToday = nextClaimed
                                    KruzSupabaseClient.upsertSavedAccount(
                                        ctx,
                                        displayName = nextName,
                                        handle = nextHandle,
                                        avatarUrl = nextAvatar,
                                        accountTier = tierRaw,
                                        avatarShape = KruzSupabaseClient.optClean(row, "avatar_shape") ?: if (nextSq) "square" else "circle",
                                        affiliatedOrg = nextAffOrg ?: "",
                                        affiliatedOrgAvatarUrl = nextAffUrl ?: "",
                                    )
                                }
                                if (syncStArr.length() > 0 || selfStory != null || stories.isNotEmpty()) {
                                    val vIds = mutableSetOf<String>()
                                    val lIds = mutableSetOf<String>()
                                    for (vi in 0 until syncViewsArr.length()) {
                                        val v = syncViewsArr.optJSONObject(vi) ?: continue
                                        val sid = v.optString("story_id")
                                        if (sid.isNotBlank()) {
                                            vIds.add(sid)
                                            if (v.optBoolean("liked", false)) lIds.add(sid)
                                        }
                                    }
                                    val sByAuth = linkedMapOf<String, MutableList<StorySlideItem>>()
                                    val sMeta = mutableMapOf<String, org.json.JSONObject>()
                                    for (si in 0 until syncStArr.length()) {
                                        val s = syncStArr.optJSONObject(si) ?: continue
                                        val aid = s.optString("author_id")
                                        val sid = s.optString("id")
                                        if (aid.isBlank() || sid.isBlank()) continue
                                        if (isStoryExpiredIso(KruzSupabaseClient.optClean(s, "expires_at"))) continue
                                        sMeta[aid] = s
                                        val locI = when (KruzSupabaseClient.optClean(s, "location_style") ?: "0") { "dark", "1" -> 1; "coral", "2" -> 2; else -> 0 }
                                        val rawTxtI = KruzSupabaseClient.optClean(s, "text_style") ?: "0"
                                        val txtI = when (rawTxtI) { "white" -> 1; "coral" -> 2; else -> rawTxtI.toIntOrNull()?.coerceAtLeast(0) ?: s.optInt("text_style", 0).coerceAtLeast(0) }
                                        sByAuth.getOrPut(aid) { mutableListOf() }.add(
                                            StorySlideItem(
                                                id = sid,
                                                type = KruzSupabaseClient.optClean(s, "slide_type") ?: "text",
                                                mediaUri = KruzSupabaseClient.optClean(s, "media_url"),
                                                mediaFit = KruzSupabaseClient.optClean(s, "media_fit") ?: "fit",
                                                sharedPost = com.kruz.app.media.parseStorySharedPostJson(s.optJSONObject("shared_post")),
                                                bgHexStart = com.kruz.app.media.parseStoryCssHex(KruzSupabaseClient.optClean(s, "bg_hex_start"), 0xFF141720L),
                                                bgHexEnd = com.kruz.app.media.parseStoryCssHex(KruzSupabaseClient.optClean(s, "bg_hex_end"), 0xFF0A0B0EL),
                                                caption = KruzSupabaseClient.optClean(s, "caption").orEmpty(),
                                                musicTag = KruzSupabaseClient.optClean(s, "music_tag"),
                                                campusSticker = KruzSupabaseClient.optClean(s, "location_label"),
                                                locationStyle = locI,
                                                locationOffsetX = s.optDouble("location_offset_x", 0.0).toFloat(),
                                                locationOffsetY = s.optDouble("location_offset_y", 0.0).toFloat(),
                                                textOverlay = KruzSupabaseClient.optClean(s, "text_overlay").orEmpty(),
                                                textStyle = txtI,
                                                timeAgo = fmtRelativeTime(KruzSupabaseClient.optClean(s, "created_at")),
                                                liked = sid in lIds,
                                                viewsCount = s.optInt("views_count", 0),
                                                stickersJson = s.optJSONArray("stickers_json")?.toString() ?: "[]",
                                                filterId = KruzSupabaseClient.optClean(s, "filter_id"),
                                            ),
                                        )
                                    }
                                    var nextSelf: StoryUserGroup? = null
                                    val nextOthers = mutableListOf<StoryUserGroup>()
                                    sByAuth.forEach { (aid, sList) ->
                                        val m = sMeta[aid] ?: return@forEach
                                        val sTier = parseTier(KruzSupabaseClient.optClean(m, "account_tier"))
                                        val sHandle = KruzSupabaseClient.optClean(m, "handle") ?: "user"
                                        val sName = KruzSupabaseClient.optClean(m, "display_name") ?: sHandle
                                        val isS = aid == uid
                                        val g = StoryUserGroup(
                                            id = aid,
                                            authorName = sName,
                                            handle = sHandle,
                                            campus = KruzSupabaseClient.optClean(m, "campus") ?: campus,
                                            initials = sName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "K" },
                                            accentHex = 0xFF2E323B,
                                            avatarUrl = KruzSupabaseClient.optClean(m, "avatar_url"),
                                            isSquareAvatar = sTier.isOrg && KruzSupabaseClient.optClean(m, "avatar_shape") == "square",
                                            verified = sTier != SubscriptionTier.FREE,
                                            isGov = sTier.isGov,
                                            affiliatedOrg = KruzSupabaseClient.optClean(m, "affiliated_org"),
                                            affiliatedOrgAvatarUrl = KruzSupabaseClient.optClean(m, "affiliated_org_avatar_url"),
                                            isSelf = isS,
                                            seen = if (isS) false else sList.all { it.id in vIds },
                                            slides = sList,
                                        )
                                        if (isS) nextSelf = g else nextOthers.add(g)
                                    }
                                    if (nextSelf != selfStory) selfStory = nextSelf
                                    if (nextOthers != stories) stories = nextOthers
                                }
                                val syncJoinedLower = syncJoined.map { it.lowercase() }.toSet()
                                if (syncCommArr.length() > 0) {
                                    val refreshed = mutableListOf<CommunityItem>()
                                    for (ci in 0 until syncCommArr.length()) {
                                        val c = syncCommArr.optJSONObject(ci) ?: continue
                                        val slug = c.optString("slug")
                                        if (slug.isBlank()) continue
                                        val existing = communities.find { it.slug == slug }
                                        val rArr = c.optJSONArray("rules")
                                        val rList = buildList {
                                            if (rArr != null) for (ri in 0 until rArr.length()) rArr.optString(ri).takeIf { it.isNotBlank() }?.let { add(it) }
                                        }
                                        val creator = KruzSupabaseClient.optClean(c, "creator_id")
                                        val myRole = syncRoles[slug.lowercase()]
                                        refreshed.add(
                                            CommunityItem(
                                                slug = slug,
                                                name = KruzSupabaseClient.optClean(c, "name") ?: existing?.name ?: slug.removePrefix("k/"),
                                                description = KruzSupabaseClient.optClean(c, "description").orEmpty(),
                                                rules = rList,
                                                campus = KruzSupabaseClient.optClean(c, "campus") ?: "ALL",
                                                accentHex = runCatching { android.graphics.Color.parseColor(KruzSupabaseClient.optClean(c, "accent_color") ?: "#FF4F04").toLong() and 0xFFFFFFFFL }.getOrDefault(0xFFFF4F04),
                                                avatarUrl = KruzSupabaseClient.optClean(c, "icon_url"),
                                                bannerUrl = KruzSupabaseClient.optClean(c, "banner_url"),
                                                creatorId = creator,
                                                membersCount = c.optInt("members_count", existing?.membersCount ?: 0),
                                                joined = slug.lowercase() in syncJoinedLower,
                                                isAdmin = (creator != null && creator == uid) || (myRole in setOf("owner", "admin", "mod")),
                                                isPrivate = c.optBoolean("is_private", false),
                                            ),
                                        )
                                    }
                                    if (refreshed != communities) communities = refreshed
                                }
                                var threadsChanged = false
                                val syncedThreads = threads.map { t ->
                                    val shouldJoin = t.community.lowercase() in syncJoinedLower
                                    if (t.joined == shouldJoin) t else {
                                        threadsChanged = true
                                        t.copy(joined = shouldJoin)
                                    }
                                }
                                if (threadsChanged) threads = syncedThreads
                                val refreshedSpaces = buildList {
                                    for (si in 0 until syncSpacesArr.length()) {
                                        syncSpacesArr.optJSONObject(si)?.let { add(parseSpaceItem(it, syncSpaceRems)) }
                                    }
                                }
                                if (refreshedSpaces.isNotEmpty() || spaces.isNotEmpty()) {
                                    if (refreshedSpaces != spaces) spaces = refreshedSpaces
                                    val spById = refreshedSpaces.associateBy { it.id }
                                    var postsChanged = false
                                    val syncedPosts = posts.map { p ->
                                        val ps = p.space ?: return@map p
                                        val latestSp = spById[ps.id] ?: return@map p
                                        if (latestSp != ps) {
                                            postsChanged = true
                                            p.copy(space = latestSp)
                                        } else p
                                    }
                                    if (postsChanged) posts = syncedPosts
                                    activeSpace?.let { cur -> spById[cur.id]?.let { latestSp -> if (latestSp != cur) activeSpace = latestSp } }
                                }
                                val parsedSyncNotifs = parseNotificationRows(nArr)
                                if ((parsedSyncNotifs.isNotEmpty() || nArr.length() == 0) && parsedSyncNotifs != notifications) {
                                    notifications = parsedSyncNotifs
                                }
                                val latest = nArr.optJSONObject(0)
                                val latestId = latest?.optString("id")?.takeIf { it.isNotBlank() }
                                if (latestId != null && latestId != lastNotifId) {
                                    if (lastNotifId != null && latest != null) {
                                        val nKind = (KruzSupabaseClient.optClean(latest, "kind") ?: "social").lowercase()
                                        if (notifPrefs.pushEnabled && notifPrefs.allowsKind(nKind)) {
                                            val parsedItem = parsedSyncNotifs.firstOrNull { it.id == latestId }
                                            if (parsedItem != null) {
                                                liveNotifBanner = parsedItem
                                                scope.launch {
                                                    delay(4200)
                                                    if (liveNotifBanner?.id == latestId) liveNotifBanner = null
                                                }
                                            }
                                            if (nKind != "call" && com.kruz.app.push.KruzNotificationHelper.shouldShowNotification(latestId)) {
                                                val meta = latest.optJSONObject("metadata")
                                                val dataMap = buildMap<String, String> {
                                                    put("notification_id", latestId)
                                                    put("kind", nKind)
                                                    put("title", parsedItem?.title ?: KruzSupabaseClient.optClean(latest, "title") ?: "Kruz")
                                                    put("body", parsedItem?.body ?: KruzSupabaseClient.optClean(latest, "body").orEmpty())
                                                    put("channel", com.kruz.app.push.KruzNotificationHelper.channelForKind(nKind))
                                                    parsedItem?.targetTab?.takeIf { it.isNotBlank() }?.let { put("target_tab", it) }
                                                    parsedItem?.targetPostId?.takeIf { it.isNotBlank() }?.let {
                                                        put("target_post_id", it)
                                                        put("post_id", it)
                                                    }
                                                    parsedItem?.targetConversationId?.takeIf { it.isNotBlank() }?.let {
                                                        put("target_conversation_id", it)
                                                        put("conversation_id", it)
                                                    }
                                                    parsedItem?.targetCommunitySlug?.takeIf { it.isNotBlank() }?.let {
                                                        put("target_community_slug", it)
                                                        put("community_slug", it)
                                                    }
                                                    parsedItem?.actorHandle?.takeIf { it.isNotBlank() }?.let { put("actor_handle", it) }
                                                    parsedItem?.actorName?.takeIf { it.isNotBlank() }?.let { put("actor_name", it) }
                                                    parsedItem?.actorAvatarUrl?.takeIf { it.isNotBlank() }?.let { put("actor_avatar_url", it) }
                                                    if (parsedItem?.actorIsSquare == true) put("actor_is_square", "true")
                                                    meta?.keys()?.forEach { mk ->
                                                        val mv = meta.opt(mk)
                                                        if (mv != null && mv != JSONObject.NULL) {
                                                            val s = mv.toString()
                                                            if (s.isNotBlank() && !s.equals("null", ignoreCase = true)) put(mk, s)
                                                        }
                                                    }
                                                }
                                                scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                                    com.kruz.app.push.KruzNotificationHelper.showRichNotification(ctx, dataMap)
                                                }
                                            }
                                        }
                                    }
                                    lastNotifId = latestId
                                }
                                val liveCalls = parseCallRecords(KruzSupabaseClient.listMyCalls())
                                if (liveCalls != myCalls) myCalls = liveCalls
                                val ringing = liveCalls.firstOrNull { it.myStatus == "ringing" && it.status != "ended" }
                                if (ringing != null && activeCall == null && (incomingCall?.id != ringing.id || incomingCall?.status != ringing.status)) {
                                    incomingCall = ringing
                                }
                                KruzSupabaseClient.fetchMonetizationStatus().onSuccess { mObj ->
                                    val nextMon = parseMonetizationStatusJson(mObj)
                                    if (nextMon != monetizationStatus) monetizationStatus = nextMon
                                }
                            } catch (ce: kotlinx.coroutines.CancellationException) {
                                throw ce
                            } catch (_: Throwable) {
                                // Ignore transient network/background errors so app never crashes on resume
                            }
                        }
                    }

                    if (showGamesHub) {
                        com.kruz.app.ui.components.KruzGamesHubSheet(
                            campus = campus,
                            currentUserId = KruzSupabaseClient.currentUserId.orEmpty(),
                            onOpenGame = { sid ->
                                showGamesHub = false
                                activeGlobalGameId = sid
                            },
                            onOpenProfile = { handle ->
                                showGamesHub = false
                                profileHandle = handle
                                profileInitialTab = 0
                                profileInitialEdit = false
                                profileInitialConnectionsTab = null
                                showProfile = true
                            },
                            onClose = { showGamesHub = false },
                            onToast = ::showToast,
                        )
                    }

                    activeGlobalGameId?.let { gid ->
                        com.kruz.app.ui.components.KruzGameBoardSheet(
                            sessionId = gid,
                            currentUserId = KruzSupabaseClient.currentUserId.orEmpty(),
                            onClose = { activeGlobalGameId = null },
                            onToast = ::showToast,
                        )
                    }

                    if (showCallsHub) {
                        KruzOverlayContainer {
                        KruzCallsHubScreen(
                            calls = myCalls,
                            friends = mutualFriends,
                            onRefresh = {
                                scope.launch {
                                    myCalls = parseCallRecords(KruzSupabaseClient.listMyCalls())
                                    mutualFriends = parseMutualFriends(KruzSupabaseClient.listMutualFriends())
                                }
                            },
                            onStartCall = { cType, cTitle, fIds, schedIso ->
                                scope.launch {
                                    KruzSupabaseClient.createCall(cType, cTitle, fIds, schedIso)
                                        .onSuccess { res ->
                                            val updated = parseCallRecords(KruzSupabaseClient.listMyCalls())
                                            myCalls = updated
                                            if (schedIso != null) {
                                                val code = KruzSupabaseClient.optClean(res, "invite_code")
                                                showToast(if (code != null) "Call scheduled · Code $code" else "Call scheduled")
                                            } else {
                                                activeCall = updated.firstOrNull { it.id == res.optString("id") }
                                            }
                                        }
                                        .onFailure { err -> showToast(err.message ?: "Could not start call") }
                                }
                            },
                            onJoinByCode = { code ->
                                scope.launch {
                                    KruzSupabaseClient.joinCallByCode(code)
                                        .onSuccess { res ->
                                            val updated = parseCallRecords(KruzSupabaseClient.listMyCalls())
                                            myCalls = updated
                                            activeCall = updated.firstOrNull { it.id == res.optString("id") }
                                        }
                                        .onFailure { err -> showToast(err.message ?: "Invalid call code") }
                                }
                            },
                            onRejoinCall = { call ->
                                scope.launch {
                                    KruzSupabaseClient.respondToCall(call.id, "join")
                                    activeCall = call
                                }
                            },
                            onCancelCall = { call ->
                                scope.launch {
                                    KruzSupabaseClient.cancelCall(call.id)
                                        .onSuccess {
                                            showToast("Scheduled call cancelled")
                                            myCalls = parseCallRecords(KruzSupabaseClient.listMyCalls())
                                        }
                                        .onFailure { err -> showToast(err.message ?: "Could not cancel call") }
                                }
                            },
                            onBack = { showCallsHub = false },
                            onToast = ::showToast,
                        )
                        }
                    }

                    val curActiveCall = activeCall
                    if (curActiveCall != null) {
                        KruzOverlayContainer {
                        KruzActiveCallOverlay(
                            call = curActiveCall,
                            friends = mutualFriends,
                            onInviteFriend = { fid ->
                                scope.launch {
                                    KruzSupabaseClient.inviteToCall(curActiveCall.id, fid)
                                        .onSuccess {
                                            showToast("Invite sent")
                                            myCalls = parseCallRecords(KruzSupabaseClient.listMyCalls())
                                            myCalls.find { it.id == curActiveCall.id }?.let { activeCall = it }
                                        }
                                        .onFailure { err -> showToast(err.message ?: "Could not invite") }
                                }
                            },
                            onEndOrLeave = {
                                scope.launch {
                                    val action = if (curActiveCall.hostId == KruzSupabaseClient.currentUserId) "end" else "leave"
                                    KruzSupabaseClient.respondToCall(curActiveCall.id, action)
                                    activeCall = null
                                    myCalls = parseCallRecords(KruzSupabaseClient.listMyCalls())
                                }
                            },
                            onToast = ::showToast,
                        )
                        }
                    }

                    var lastObservedIncomingCallId by remember { mutableStateOf<String?>(null) }
                    LaunchedEffect(incomingCall?.id, activeCall?.id) {
                        if (isRobolectric || previewData != null || initialPreviewRoute != null) return@LaunchedEffect
                        val cur = incomingCall
                        if (cur != null && activeCall == null) {
                            lastObservedIncomingCallId = cur.id
                            val host = cur.participants.firstOrNull { it.role == "host" } ?: cur.participants.firstOrNull()
                            val callMode = when (com.kruz.app.ui.screens.resolveCallVisualKind(cur)) {
                                com.kruz.app.ui.screens.KruzCallVisualKind.GROUP -> "group"
                                com.kruz.app.ui.screens.KruzCallVisualKind.MULTI -> "multi"
                                com.kruz.app.ui.screens.KruzCallVisualKind.DIRECT -> "direct"
                            }
                            val partArr = org.json.JSONArray()
                            cur.participants
                                .filter { it.userId != KruzSupabaseClient.currentUserId }
                                .take(2)
                                .forEach { pt ->
                                    partArr.put(
                                        JSONObject()
                                            .put("user_id", pt.userId)
                                            .put("name", pt.displayName)
                                            .put("handle", pt.handle)
                                            .put("avatar_url", pt.avatarUrl ?: ""),
                                    )
                                }
                            val data = buildMap<String, String> {
                                put("call_id", cur.id)
                                put("call_type", cur.callType)
                                put("call_mode", callMode)
                                put("invite_code", cur.inviteCode)
                                put("title", cur.groupName?.takeIf { it.isNotBlank() } ?: cur.title)
                                host?.displayName?.let { put("caller_name", it) }
                                host?.avatarUrl?.let { put("caller_avatar_url", it) }
                                cur.groupName?.let { put("group_name", it) }
                                cur.groupAvatarUrl?.let { put("group_avatar_url", it) }
                                if (partArr.length() > 0) put("participant_avatars", partArr.toString())
                            }
                            com.kruz.app.push.KruzIncomingCallService.startIncomingCall(ctx, data)
                        } else if (activeCall != null || lastObservedIncomingCallId != null) {
                            // Only stop ringing when a call is actually answered or an observed incoming call ended;
                            // never kill an FCM-started ringtone during cold start while listMyCalls() is still loading.
                            lastObservedIncomingCallId = null
                            com.kruz.app.push.KruzIncomingCallService.stop(ctx)
                        }
                    }

                    val curIncomingCall = incomingCall
                    if (curIncomingCall != null && activeCall == null) {
                        KruzOverlayContainer {
                        KruzIncomingCallOverlay(
                            call = curIncomingCall,
                            onAccept = {
                                if (!isRobolectric) com.kruz.app.push.KruzIncomingCallService.stop(ctx)
                                scope.launch {
                                    KruzSupabaseClient.respondToCall(curIncomingCall.id, "join")
                                    activeCall = curIncomingCall
                                    incomingCall = null
                                }
                            },
                            onDecline = {
                                if (!isRobolectric) com.kruz.app.push.KruzIncomingCallService.stop(ctx)
                                scope.launch {
                                    KruzSupabaseClient.respondToCall(curIncomingCall.id, "decline")
                                    incomingCall = null
                                    myCalls = parseCallRecords(KruzSupabaseClient.listMyCalls())
                                }
                            },
                        )
                        }
                    }

                    // X-style Multi-Account Switcher Bottom Sheet (max 10 accounts)
                    LaunchedEffect(showAccountSwitcher) {
                        if (showAccountSwitcher && !isRobolectric) {
                            try {
                                val ids = savedAccounts.map { it.userId }.filter { it.isNotBlank() }
                                if (ids.isNotEmpty()) {
                                    val rows = KruzSupabaseClient.fetchProfilesByIds(ids)
                                    if (rows.length() > 0) {
                                        KruzSupabaseClient.refreshSavedAccountProfiles(ctx, rows)
                                        savedAccounts = KruzSupabaseClient.listSavedAccounts(ctx)
                                    }
                                }
                            } catch (ce: kotlinx.coroutines.CancellationException) {
                                throw ce
                            } catch (_: Throwable) {
                                // Keep existing saved accounts on transient failure
                            }
                        }
                    }
                    if (showAccountSwitcher) {
                        KruzDraggableSheet(
                            defaultHeightFraction = null,
                            allowExpand = false,
                            maxTabletWidth = 500.dp,
                            onDismiss = { showAccountSwitcher = false },
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 18.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Accounts", color = palette.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                                    Text("${savedAccounts.size}/${KruzSupabaseClient.MAX_SAVED_ACCOUNTS}", color = palette.inkMuted, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                }
                                savedAccounts.forEach { acc ->
                                    val isCurrent = acc.userId == KruzSupabaseClient.currentUserId
                                    val accTier = parseTier(acc.accountTier)
                                    val accSquare = accTier.isOrg && acc.avatarShape == "square"
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(if (isCurrent) palette.bgCard else palette.bgSubtle)
                                            .clickable {
                                                if (!isCurrent && KruzSupabaseClient.switchAccount(ctx, acc.userId)) {
                                                    resetAccountState()
                                                    showAccountSwitcher = false
                                                    scope.launch { drawerState.close() }
                                                    accountSwitchNonce += 1
                                                    showToast("Switched to @${acc.handle}")
                                                } else {
                                                    showAccountSwitcher = false
                                                }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            KruzAvatar(
                                                initials = acc.displayName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "K" },
                                                colorHex = 0xFF2E323B,
                                                drawableRes = null,
                                                avatarUrl = acc.avatarUrl,
                                                size = 38.dp,
                                                isSquare = accSquare,
                                            )
                                            Column {
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    Text(acc.displayName, color = palette.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                                                    if (accTier != SubscriptionTier.FREE) {
                                                        VerifiedBadge(size = 13.5.dp, isOrg = accTier.isOrg, isGov = accTier.isGov)
                                                    }
                                                    if (!acc.affiliatedOrg.isNullOrBlank()) {
                                                        KruzAffiliateBadge(orgName = acc.affiliatedOrg!!, avatarUrl = acc.affiliatedOrgAvatarUrl, size = 13.5.dp)
                                                    }
                                                }
                                                Text("@${acc.handle}", color = palette.inkMuted, fontSize = 12.sp)
                                            }
                                        }
                                        if (isCurrent) {
                                            Icon(KruzIcons.CheckBold, contentDescription = "Active", tint = palette.brand, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                                if (savedAccounts.size < KruzSupabaseClient.MAX_SAVED_ACCOUNTS) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(44.dp)
                                                .clip(CircleShape)
                                                .background(palette.bgCard)
                                                .clickable {
                                                    showAccountSwitcher = false
                                                    scope.launch { drawerState.close() }
                                                    authStage = "login"
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text("Add existing", color = palette.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                        }
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(44.dp)
                                                .clip(CircleShape)
                                                .background(palette.btnSolidBg)
                                                .clickable {
                                                    showAccountSwitcher = false
                                                    scope.launch { drawerState.close() }
                                                    authStage = "signup_1"
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text("Create account", color = palette.btnSolidInk, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                } else {
                                    Text("Maximum 10 accounts reached.", color = palette.inkMuted, fontSize = 12.5.sp)
                                }
                            }
                        }
                    }

                    val curMedia = openMediaPayload
                    if (curMedia != null) {
                        KruzOverlayContainer {
                        val syncedPost = curMedia.postId.takeIf { it.isNotBlank() }?.let { pid -> posts.find { it.id == pid } }
                        val syncedSquad = if (syncedPost == null) curMedia.postId.takeIf { it.isNotBlank() }?.let { pid -> threads.find { it.id == pid } } else null
                        val livePayload = when {
                            syncedPost != null -> curMedia.copy(
                                authorAvatarUrl = syncedPost.avatarUrl ?: if (syncedPost.handle == selfHandle) userAvatarUrl else curMedia.authorAvatarUrl,
                                authorIsSquare = syncedPost.isSquareAvatar,
                                authorVerified = syncedPost.verified,
                                authorIsOrg = syncedPost.isSquareAvatar,
                                authorIsGov = syncedPost.isGov,
                                authorAffiliatedOrg = syncedPost.affiliatedOrg,
                                authorAffiliatedOrgAvatarUrl = syncedPost.affiliatedOrgAvatarUrl,
                                likes = syncedPost.likes,
                                reposts = syncedPost.reposts,
                                replies = syncedPost.replies.size,
                                liked = syncedPost.liked,
                                reposted = syncedPost.reposted,
                                bookmarked = syncedPost.bookmarked,
                            )
                            syncedSquad != null -> curMedia.copy(
                                authorAvatarUrl = if (syncedSquad.anonymousMask) null else (syncedSquad.authorAvatarUrl ?: syncedSquad.communityAvatarUrl),
                                authorIsSquare = !syncedSquad.anonymousMask && syncedSquad.authorIsSquare,
                                authorVerified = !syncedSquad.anonymousMask && syncedSquad.authorVerified,
                                authorIsOrg = !syncedSquad.anonymousMask && syncedSquad.authorIsSquare,
                                authorIsGov = !syncedSquad.anonymousMask && syncedSquad.authorIsGov,
                                authorAffiliatedOrg = if (syncedSquad.anonymousMask) null else syncedSquad.affiliatedOrg,
                                authorAffiliatedOrgAvatarUrl = if (syncedSquad.anonymousMask) null else syncedSquad.affiliatedOrgAvatarUrl,
                                likes = syncedSquad.score,
                                reposts = syncedSquad.reposts,
                                replies = syncedSquad.commentCount,
                                liked = syncedSquad.userVote == 1,
                                reposted = syncedSquad.reposted,
                                bookmarked = syncedSquad.bookmarked,
                            )
                            else -> curMedia
                        }
                        KruzMediaLightbox(
                            payload = livePayload,
                            onDismiss = { openMediaPayload = null },
                            onOpenProfile = { handle ->
                                openMediaPayload = null
                                profileHandle = handle
                                profileInitialTab = 0
                                profileInitialConnectionsTab = null
                                showProfile = true
                            },
                            onToggleLike = { pid ->
                                val pTarget = posts.find { it.id == pid }
                                if (pTarget != null) {
                                    val nowLiked = !pTarget.liked
                                    posts = posts.map { if (it.id == pid) it.copy(liked = nowLiked, likes = (it.likes + if (nowLiked) 1 else -1).coerceAtLeast(0)) else it }
                                    if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                        scope.launch { KruzSupabaseClient.togglePostEngagement(pid, "like", nowLiked) }
                                    }
                                } else {
                                    val sq = threads.find { it.id == pid }
                                    if (sq != null) {
                                        val nextVote = if (sq.userVote == 1) 0 else 1
                                        val delta = nextVote - sq.userVote
                                        threads = threads.map { if (it.id == pid) it.copy(userVote = nextVote, score = it.score + delta) else it }
                                        if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                            scope.launch { KruzSupabaseClient.setSquadVote(pid, nextVote) }
                                        }
                                    }
                                }
                            },
                            onToggleRepost = { pid ->
                                val pTarget = posts.find { it.id == pid }
                                if (pTarget != null) {
                                    val nowRep = !pTarget.reposted
                                    posts = posts.map { if (it.id == pid) it.copy(reposted = nowRep, reposts = (it.reposts + if (nowRep) 1 else -1).coerceAtLeast(0)) else it }
                                    if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                        scope.launch { KruzSupabaseClient.togglePostEngagement(pid, "repost", nowRep) }
                                    }
                                } else {
                                    val sq = threads.find { it.id == pid }
                                    if (sq != null) {
                                        val nowRep = !sq.reposted
                                        threads = threads.map { if (it.id == pid) it.copy(reposted = nowRep, reposts = (it.reposts + if (nowRep) 1 else -1).coerceAtLeast(0)) else it }
                                        if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                            scope.launch { KruzSupabaseClient.togglePostEngagement(pid, "repost", nowRep) }
                                        }
                                    }
                                }
                            },
                            onToggleBookmark = { pid ->
                                val pTarget = posts.find { it.id == pid }
                                val sqTarget = threads.find { it.id == pid }
                                val was = (pTarget?.bookmarked ?: sqTarget?.bookmarked) == true
                                val nowSaved = !was
                                if (pTarget != null) {
                                    posts = posts.map { if (it.id == pid) it.copy(bookmarked = nowSaved) else it }
                                } else if (sqTarget != null) {
                                    threads = threads.map { if (it.id == pid) it.copy(bookmarked = nowSaved) else it }
                                }
                                if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
                                    scope.launch { KruzSupabaseClient.togglePostEngagement(pid, "bookmark", nowSaved) }
                                }
                                showToast(if (was) "Removed from Bookmarks" else "Added to Bookmarks")
                            },
                            onToast = ::showToast,
                        )
                        }
                    }

                    val curBrowser = browserUrl
                    if (curBrowser != null) {
                        KruzOverlayContainer {
                        KruzInAppBrowserSheet(
                            rawUrl = curBrowser,
                            onDismiss = { browserUrl = null },
                            onToast = ::showToast,
                        )
                        }
                    }

                    if (showCreateSpace) {
                        KruzOverlayContainer {
                        KruzCreateSpaceSheet(
                            campus = campus,
                            onCreate = handleCreateSpace,
                            onDismiss = { showCreateSpace = false },
                        )
                        }
                    }

                    if (initialPreviewRoute == "image_cropper") {
                        val sampleBmp = remember {
                            android.graphics.Bitmap.createBitmap(800, 600, android.graphics.Bitmap.Config.ARGB_8888).apply {
                                val c = android.graphics.Canvas(this)
                                val paint = android.graphics.Paint().apply {
                                    shader = android.graphics.LinearGradient(
                                        0f, 0f, 800f, 600f,
                                        intArrayOf(0xFF1F2937.toInt(), 0xFFFF4F04.toInt(), 0xFF111827.toInt()),
                                        null,
                                        android.graphics.Shader.TileMode.CLAMP,
                                    )
                                }
                                c.drawRect(0f, 0f, 800f, 600f, paint)
                            }
                        }
                        KruzImageCropperOverlay(
                            sourceUri = null,
                            previewBitmap = sampleBmp,
                            aspect = KruzCropAspect.AVATAR_CIRCLE,
                            title = "Move and scale",
                            onCancel = {},
                            onApply = { _ -> },
                        )
                    }
                    }
                    renderModalsAndSync()
                }
            }

            if (isExpanded) {
                Row(modifier = Modifier.fillMaxSize().background(palette.bgCanvas)) {
                    if (!pipHostState.isInPipMode) {
                        KruzPermanentNavigationRail(
                            activeTab = activeTab,
                            activeSheet = activeSheet,
                            showProfile = showProfile,
                            showCallsHub = showCallsHub,
                            showSearch = showSearch,
                            unreadMessages = chats.sumOf { it.unread },
                            unreadNotifs = unreadNotifs,
                            bookmarkedCount = bookmarkedCount,
                            campus = campus,
                            walletBalanceLabel = "",
                            userName = userName,
                            selfHandle = selfHandle,
                            subscriptionTier = subscriptionTier,
                            isSquareAvatar = isSquareAvatar,
                            userAvatarRes = userAvatarRes,
                            userAvatarUrl = userAvatarUrl,
                            themeMode = themeMode,
                            onSelectTab = { tab ->
                                activeSheet = null
                                showProfile = false
                                showCallsHub = false
                                showSearch = false
                                openPulsePostId = null
                                openSquadPostId = null
                                openCommunityPageSlug = null
                                if (tab != KruzTab.CHAT) chatRoomOpen = false
                                activeTab = tab
                            },
                            onCompose = {
                                composeInitialScheduled = null
                                composeInitialDraft = null
                                composeInitialMode = if (activeTab == KruzTab.SQUADS) "Squad" else "Post"
                                showCompose = true
                            },
                            onOpenSearch = {
                                activeSheet = null
                                showProfile = false
                                showCallsHub = false
                                searchInitialTab = 0
                                showSearch = true
                            },
                            onOpenNotifications = {
                                showProfile = false
                                showCallsHub = false
                                showSearch = false
                                activeSheet = "notifications"
                            },
                            onOpenCalls = {
                                activeSheet = null
                                showProfile = false
                                showSearch = false
                                if (KruzSupabaseClient.isSignedIn) {
                                    scope.launch {
                                        myCalls = parseCallRecords(KruzSupabaseClient.listMyCalls())
                                        mutualFriends = parseMutualFriends(KruzSupabaseClient.listMutualFriends())
                                    }
                                }
                                showCallsHub = true
                            },
                            onOpenWallet = {
                                showProfile = false
                                showCallsHub = false
                                showSearch = false
                                walletInitialSection = "cash"
                                activeSheet = "wallet"
                            },
                            onOpenCreatorStudio = {
                                showProfile = false
                                showCallsHub = false
                                showSearch = false
                                activeSheet = "creator_studio"
                            },
                            onOpenBookmarks = {
                                showProfile = false
                                showCallsHub = false
                                showSearch = false
                                activeSheet = "bookmarks"
                            },
                            onOpenPremium = {
                                showProfile = false
                                showCallsHub = false
                                showSearch = false
                                activeSheet = "premium"
                            },
                            onOpenSpaces = {
                                activeSheet = null
                                showProfile = false
                                showCallsHub = false
                                showSearch = false
                                openPulsePostId = null
                                activeTab = KruzTab.PULSE
                                expandSpacesNonce += 1
                            },
                            onOpenProfile = {
                                activeSheet = null
                                showCallsHub = false
                                showSearch = false
                                profileHandle = selfHandle
                                profileInitialTab = 0
                                profileInitialEdit = false
                                profileInitialConnectionsTab = null
                                showProfile = true
                            },
                            onOpenCampusPicker = { showCampusPicker = true },
                            onOpenSettings = {
                                showProfile = false
                                showCallsHub = false
                                showSearch = false
                                activeSheet = "settings"
                            },
                            onCycleTheme = {
                                val modes = KruzThemeMode.entries
                                themeMode = modes[(modes.indexOf(themeMode) + 1) % modes.size]
                                saveDeviceTheme(ctx, themeMode)
                                showToast("Theme: ${themeMode.label}")
                            },
                            onOpenAccountSwitcher = {
                                savedAccounts = KruzSupabaseClient.listSavedAccounts(ctx)
                                showAccountSwitcher = true
                            },
                            draftsScheduledCount = savedDrafts.size + scheduledPosts.size,
                            onOpenDraftsScheduled = {
                                showProfile = false
                                showCallsHub = false
                                showSearch = false
                                creatorStudioInitialView = "drafts"
                                activeSheet = "creator_studio"
                            },
                            onOpenPostMarket = {
                                showProfile = false
                                showCallsHub = false
                                showSearch = false
                                activeSheet = "post_market"
                            },
                        )
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        appMainContent()
                    }
                }
            } else {
                ModalNavigationDrawer(
                    drawerState = drawerState,
                    gesturesEnabled = drawerGestureAllowed || drawerState.isOpen,
                    drawerContent = {
                        ModalDrawerSheet(
                            drawerContainerColor = palette.bgCanvas,
                            windowInsets = WindowInsets(0, 0, 0, 0),
                            modifier = Modifier.width(292.dp).fillMaxHeight(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(palette.bgCanvas)
                                    .statusBarsPadding()
                                    .navigationBarsPadding(),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 22.dp, end = 22.dp, top = 16.dp, bottom = 14.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        Box(
                                            modifier = Modifier.clickable {
                                                scope.launch { drawerState.close() }
                                                profileHandle = selfHandle
                                                profileInitialTab = 0
                                                profileInitialEdit = false
                                                profileInitialConnectionsTab = null
                                                showProfile = true
                                            },
                                        ) {
                                            KruzAvatar(
                                                initials = userName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "K" },
                                                colorHex = 0xFF2E323B,
                                                drawableRes = userAvatarRes,
                                                avatarUrl = userAvatarUrl,
                                                isSelfAvatar = true,
                                                size = 44.dp,
                                                isSquare = isSquareAvatar,
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(palette.bgCard)
                                                .clickable {
                                                    savedAccounts = KruzSupabaseClient.listSavedAccounts(ctx)
                                                    scope.launch { drawerState.close() }
                                                    showAccountSwitcher = true
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(KruzIcons.PlusBold, contentDescription = "Switch or add account", tint = palette.inkPrimary, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    Spacer(Modifier.height(12.dp))
                                    Column(
                                        modifier = Modifier.clickable {
                                            scope.launch { drawerState.close() }
                                            profileHandle = selfHandle
                                            profileInitialTab = 0
                                            profileInitialEdit = false
                                            profileInitialConnectionsTab = null
                                            showProfile = true
                                        },
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(userName.ifBlank { "Kruz User" }, color = palette.inkPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, letterSpacing = (-0.4).sp)
                                            if (subscriptionTier != SubscriptionTier.FREE) {
                                                VerifiedBadge(size = 15.dp, isOrg = subscriptionTier.isOrg, isGov = subscriptionTier.isGov)
                                            }
                                            if (!userAffiliatedOrg.isNullOrBlank()) {
                                                KruzAffiliateBadge(orgName = userAffiliatedOrg!!, avatarUrl = userAffiliatedOrgAvatarUrl, size = 15.dp)
                                            }
                                        }
                                        Text(if (selfHandle.isNotBlank()) "@$selfHandle" else "@kruz_user", color = palette.inkMuted, fontSize = 13.5.sp)
                                        Spacer(Modifier.height(12.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                            Text(
                                                buildAnnotatedString {
                                                    withStyle(SpanStyle(color = palette.inkPrimary, fontWeight = FontWeight.Bold)) { append(String.format("%,d", followingCount)) }
                                                    withStyle(SpanStyle(color = palette.inkMuted)) { append(" Following") }
                                                },
                                                fontSize = 13.5.sp,
                                                modifier = Modifier.clickable {
                                                    scope.launch { drawerState.close() }
                                                    profileHandle = selfHandle
                                                    profileInitialTab = 0
                                                    profileInitialEdit = false
                                                    profileInitialConnectionsTab = "Following"
                                                    showProfile = true
                                                },
                                            )
                                            Text(
                                                buildAnnotatedString {
                                                    withStyle(SpanStyle(color = palette.inkPrimary, fontWeight = FontWeight.Bold)) { append(String.format("%,d", followersCount)) }
                                                    withStyle(SpanStyle(color = palette.inkMuted)) { append(" Followers") }
                                                },
                                                fontSize = 13.5.sp,
                                                modifier = Modifier.clickable {
                                                    scope.launch { drawerState.close() }
                                                    profileHandle = selfHandle
                                                    profileInitialTab = 0
                                                    profileInitialEdit = false
                                                    profileInitialConnectionsTab = "Followers"
                                                    showProfile = true
                                                },
                                            )
                                        }
                                    }
                                }

                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .verticalScroll(rememberScrollState())
                                        .padding(vertical = 4.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    DrawerMenuRow(KruzIcons.User, "Profile") {
                                        scope.launch { drawerState.close() }
                                        profileHandle = selfHandle
                                        profileInitialTab = 0
                                        profileInitialEdit = false
                                        profileInitialConnectionsTab = null
                                        showProfile = true
                                    }
                                    DrawerMenuRow(KruzIcons.Crown, "Premium") {
                                        scope.launch { drawerState.close() }
                                        activeSheet = "premium"
                                    }
                                    DrawerMenuRow(KruzIcons.Coins, "Monetization") {
                                        scope.launch { drawerState.close() }
                                        activeSheet = "creator_studio"
                                    }
                                    DrawerMenuRow(KruzIcons.ChartLineUp, "Creator Studio") {
                                        scope.launch { drawerState.close() }
                                        creatorStudioInitialView = "home"
                                        activeSheet = "creator_studio"
                                    }
                                    DrawerMenuRow(
                                        KruzIcons.CalendarBlank,
                                        "Drafts & Scheduled",
                                        meta = (savedDrafts.size + scheduledPosts.size).takeIf { it > 0 }?.toString(),
                                    ) {
                                        scope.launch { drawerState.close() }
                                        creatorStudioInitialView = "drafts"
                                        activeSheet = "creator_studio"
                                    }
                                    DrawerMenuRow(KruzIcons.TrendUp, "Post Market") {
                                        scope.launch { drawerState.close() }
                                        activeSheet = "post_market"
                                    }
                                    DrawerMenuRow(
                                        KruzIcons.Wallet,
                                        "Wallet",
                                    ) {
                                        scope.launch { drawerState.close() }
                                        walletInitialSection = "cash"
                                        activeSheet = "wallet"
                                    }
                                    DrawerMenuRow(
                                        KruzIcons.BookmarkSimple,
                                        "Bookmarks",
                                    ) {
                                        scope.launch { drawerState.close() }
                                        activeSheet = "bookmarks"
                                    }
                                    DrawerMenuRow(KruzIcons.UsersThree, "Squads") {
                                        scope.launch { drawerState.close() }
                                        showProfile = false
                                        openPulsePostId = null
                                        activeTab = KruzTab.SQUADS
                                    }
                                    DrawerMenuRow(KruzIcons.Phone, "Calls") {
                                        scope.launch {
                                            drawerState.close()
                                            if (KruzSupabaseClient.isSignedIn) {
                                                myCalls = parseCallRecords(KruzSupabaseClient.listMyCalls())
                                                mutualFriends = parseMutualFriends(KruzSupabaseClient.listMutualFriends())
                                            }
                                        }
                                        showCallsHub = true
                                    }
                                    DrawerMenuRow(KruzIcons.Broadcast, "Live Spaces") {
                                        scope.launch { drawerState.close() }
                                        showProfile = false
                                        openPulsePostId = null
                                        activeTab = KruzTab.PULSE
                                        expandSpacesNonce += 1
                                    }
                                    DrawerMenuRow(KruzIcons.Crown, "Campus Games") {
                                        scope.launch { drawerState.close() }
                                        showGamesHub = true
                                    }
                                    DrawerMenuRow(KruzIcons.MapPin, "Campus") {
                                        scope.launch { drawerState.close() }
                                        showCampusPicker = true
                                    }
                                }

                                HorizontalDivider(color = palette.borderHairline)
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        KruzThemeToggleButton(
                                            themeMode = themeMode,
                                            onCycle = {
                                                val modes = KruzThemeMode.entries
                                                themeMode = modes[(modes.indexOf(themeMode) + 1) % modes.size]
                                                saveDeviceTheme(ctx, themeMode)
                                                showToast("Theme: ${themeMode.label}")
                                            },
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(palette.bgCard)
                                                .clickable {
                                                    scope.launch { drawerState.close() }
                                                    activeSheet = "settings"
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = KruzIcons.GearSix,
                                                contentDescription = "Settings & Privacy",
                                                tint = palette.inkPrimary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text("Data Saver", color = palette.inkSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        KruzSwitch(checked = dataSaver, onCheckedChange = { dataSaver = it })
                                    }
                                }
                            }
                        }
                    },
                ) {
                    if (isMedium && !pipHostState.isInPipMode) {
                        Row(modifier = Modifier.fillMaxSize().background(palette.bgCanvas)) {
                            KruzNavigationRail(
                                activeTab = activeTab,
                                unreadMessages = chats.sumOf { it.unread },
                                unreadNotifs = unreadNotifs,
                                userAvatarRes = userAvatarRes,
                                userAvatarUrl = userAvatarUrl,
                                userInitials = userName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "K" },
                                isSquareAvatar = isSquareAvatar,
                                onSelectTab = { tab ->
                                    activeSheet = null
                                    showProfile = false
                                    showCallsHub = false
                                    showSearch = false
                                    openPulsePostId = null
                                    openSquadPostId = null
                                    openCommunityPageSlug = null
                                    if (tab != KruzTab.CHAT) chatRoomOpen = false
                                    activeTab = tab
                                },
                                onCompose = {
                                    composeInitialScheduled = null
                                    composeInitialDraft = null
                                    composeInitialMode = if (activeTab == KruzTab.SQUADS) "Squad" else "Post"
                                    showCompose = true
                                },
                                onOpenNotifications = {
                                    showProfile = false
                                    showCallsHub = false
                                    showSearch = false
                                    activeSheet = "notifications"
                                },
                                onOpenCalls = {
                                    activeSheet = null
                                    showProfile = false
                                    showSearch = false
                                    if (KruzSupabaseClient.isSignedIn) {
                                        scope.launch {
                                            myCalls = parseCallRecords(KruzSupabaseClient.listMyCalls())
                                            mutualFriends = parseMutualFriends(KruzSupabaseClient.listMutualFriends())
                                        }
                                    }
                                    showCallsHub = true
                                },
                                onOpenWallet = {
                                    showProfile = false
                                    showCallsHub = false
                                    showSearch = false
                                    walletInitialSection = "cash"
                                    activeSheet = "wallet"
                                },
                                onOpenDrawer = { scope.launch { drawerState.open() } },
                                activeSheet = activeSheet,
                                showProfile = showProfile,
                                showCallsHub = showCallsHub,
                                showSearch = showSearch,
                                onOpenSearch = {
                                    activeSheet = null
                                    showProfile = false
                                    showCallsHub = false
                                    searchInitialTab = 0
                                    showSearch = true
                                },
                            )
                            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                appMainContent()
                            }
                        }
                    } else {
                        appMainContent()
                    }
                }
            }
            }
            if (KruzSupabaseClient.isSignedIn && ownerModeration?.isRestricted == true && authStage == null && !showProfile && activeSheet == null && activeTab == KruzTab.PULSE) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 56.dp, start = 12.dp, end = 12.dp)
                        .widthIn(max = 680.dp)
                        .fillMaxWidth(),
                ) {
                    KruzRestrictedOwnerBanner(
                        moderation = ownerModeration!!,
                        onAppeal = { showAppealSheet = true },
                    )
                }
            }
            if (KruzSupabaseClient.isSignedIn && ownerModeration?.isSuspended == true && authStage == null) {
                KruzOverlayContainer {
                KruzSuspendedAccountGate(
                    handle = selfHandle.ifBlank { "kruz_user" },
                    moderation = ownerModeration!!,
                    onSubmitAppeal = { message, cb ->
                        scope.launch {
                            KruzSupabaseClient.submitAccountAppeal(message).onSuccess { res ->
                                val raw = res.optJSONObject("appeal")
                                val appState = if (raw != null && raw.optString("id").isNotBlank()) {
                                    KruzAccountAppealState(
                                        id = raw.optString("id"),
                                        appealType = KruzSupabaseClient.optClean(raw, "appeal_type") ?: "suspended",
                                        message = KruzSupabaseClient.optClean(raw, "message").orEmpty(),
                                        status = KruzSupabaseClient.optClean(raw, "status") ?: "pending",
                                        reviewerNote = KruzSupabaseClient.optClean(raw, "reviewer_note").orEmpty(),
                                        createdAt = KruzSupabaseClient.optClean(raw, "created_at").orEmpty(),
                                    )
                                } else null
                                ownerModeration = ownerModeration?.copy(latestAppeal = appState)
                                showToast("Appeal submitted")
                                cb(true, null)
                            }.onFailure { err ->
                                cb(false, KruzSupabaseClient.toFriendlyErrorMessage(err, "Could not submit your appeal right now."))
                            }
                        }
                    },
                    onSwitchAccount = { showAccountSwitcher = true },
                    onSignOut = {
                        val outUid = KruzSupabaseClient.currentUserId
                        val outTok = KruzSupabaseClient.accessToken
                        if (!isRobolectric) {
                            scope.launch { KruzSupabaseClient.unregisterPushTokenForUser(ctx, outUid, outTok) }
                        }
                        KruzSupabaseClient.signOut(ctx)
                        resetAccountState()
                        posts = emptyList()
                        threads = emptyList()
                        reels = emptyList()
                        stories = emptyList()
                        marketAssets = emptyList()
                        walletTxs = emptyList()
                        selfHandle = ""
                        userName = ""
                        authStage = "welcome"
                    },
                )
                }
            }
            if (showAppealSheet && ownerModeration != null) {
                KruzOverlayContainer {
                KruzAccountAppealSheet(
                    moderation = ownerModeration!!,
                    onSubmitAppeal = { message, cb ->
                        scope.launch {
                            KruzSupabaseClient.submitAccountAppeal(message).onSuccess { res ->
                                val raw = res.optJSONObject("appeal")
                                val appState = if (raw != null && raw.optString("id").isNotBlank()) {
                                    KruzAccountAppealState(
                                        id = raw.optString("id"),
                                        appealType = KruzSupabaseClient.optClean(raw, "appeal_type") ?: "suspended",
                                        message = KruzSupabaseClient.optClean(raw, "message").orEmpty(),
                                        status = KruzSupabaseClient.optClean(raw, "status") ?: "pending",
                                        reviewerNote = KruzSupabaseClient.optClean(raw, "reviewer_note").orEmpty(),
                                        createdAt = KruzSupabaseClient.optClean(raw, "created_at").orEmpty(),
                                    )
                                } else null
                                ownerModeration = ownerModeration?.copy(latestAppeal = appState)
                                showToast("Appeal submitted")
                                cb(true, null)
                            }.onFailure { err ->
                                cb(false, KruzSupabaseClient.toFriendlyErrorMessage(err, "Could not submit your appeal right now."))
                            }
                        }
                    },
                    onDismiss = { showAppealSheet = false },
                )
                }
            }
            liveNotifBanner?.let { bn ->
                val bnSafeBody = remember(bn.body) { com.kruz.app.push.KruzNotificationHelper.sanitizeForInAppDisplay(bn.body) }
                val bnIsSticker = !bn.stickerUrl.isNullOrBlank() || bn.mediaType.equals("sticker", ignoreCase = true)
                val bnIsEmojiOnly = remember(bnSafeBody) { com.kruz.app.push.KruzNotificationHelper.isCustomEmojiOnly(bnSafeBody) }
                LaunchedEffect(bn.id, bn.customEmojiUrl) {
                    val m = bn.metadataJson
                    val ceId = m?.optString("custom_emoji_id")?.takeIf { it.isNotBlank() && it != "null" }
                    val ceUrl = bn.customEmojiUrl?.takeIf { it.isNotBlank() }
                        ?: m?.optString("custom_emoji_url")?.takeIf { it.isNotBlank() && it != "null" }
                    if (!ceId.isNullOrBlank() && !ceUrl.isNullOrBlank()) {
                        com.kruz.app.ui.components.KruzCustomEmojiRegistry.registerDisplayOnly(
                            com.kruz.app.model.CustomEmojiItem(
                                id = ceId,
                                shortcode = m?.optString("custom_emoji_shortcode")?.takeIf { it.isNotBlank() && it != "null" } ?: "emoji",
                                imageUrl = ceUrl,
                                isAnimated = m?.optBoolean("custom_emoji_animated", false) == true,
                                creatorId = "",
                            ),
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                        .widthIn(max = 520.dp)
                        .fillMaxWidth()
                        .shadow(10.dp, RoundedCornerShape(18.dp))
                        .clip(RoundedCornerShape(18.dp))
                        .background(palette.sheetBg)
                        .border(1.dp, palette.brand.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                        .clickable { openNotificationTarget(bn) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    KruzAvatar(
                        initials = bn.actorInitials.ifBlank { "K" },
                        colorHex = bn.accentHex,
                        drawableRes = bn.avatarRes,
                        avatarUrl = bn.actorAvatarUrl,
                        size = 34.dp,
                        isSquare = bn.actorIsSquare,
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(bn.title, color = palette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (bnIsSticker && !bn.stickerUrl.isNullOrBlank()) {
                            com.kruz.app.ui.components.KruzMediaImage(
                                resId = null,
                                url = bn.stickerUrl,
                                contentDescription = "Sticker",
                                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                                maxDecodeDim = 160,
                                showPlaceholderBackground = false,
                                modifier = Modifier.size(34.dp).clip(RoundedCornerShape(6.dp)),
                            )
                        } else if (bnIsSticker) {
                            Text("Sticker", color = palette.inkSecondary, fontSize = 11.5.sp, maxLines = 1)
                        } else if (bnSafeBody.isNotBlank()) {
                            com.kruz.app.ui.components.KruzRichText(
                                text = bnSafeBody,
                                color = palette.inkSecondary,
                                fontSize = if (bnIsEmojiOnly) 18.sp else 11.5.sp,
                                lineHeight = if (bnIsEmojiOnly) 22.sp else 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (!bn.postMediaUrl.isNullOrBlank()) {
                        com.kruz.app.ui.screens.NotificationMediaSquareThumb(
                            url = bn.postMediaUrl,
                            mediaCount = bn.postMediaCount,
                            isVideo = bn.postMediaIsVideo,
                            size = 36.dp,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(palette.bgCard)
                            .clickable { liveNotifBanner = null },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.XBold, contentDescription = "Dismiss", tint = palette.inkMuted, modifier = Modifier.size(11.dp))
                    }
                }
            }
            val toastBottomNavVisible = isCompact && curAuthStage == null && !isThreadOpen && !isChatRoomOpen && !imeOpen && !showProfile && !showCompose && !showSearch && openStoryIdx == null && !showStoryComposer && activeSheet == null && !anyShareSheetOpen && repostNoteReelId == null && repostSheetPulse == null && repostSheetSquad == null
            KruzToastBanner(
                visible = !toastMsg.isNullOrBlank() && lastToastText.isNotBlank(),
                text = toastMsg?.takeIf { it.isNotBlank() } ?: lastToastText,
                brandColor = palette.brand,
                bottomNavVisible = toastBottomNavVisible,
                hasMiniSpace = hasMiniSpace,
                autoHideChrome = autoHideChrome && curAuthStage == null,
                chromeHideRatio = chromeHideState.floatValue,
                onDismiss = { toastMsg = null },
            )
            if (showColdLaunchSplash) {
                KruzOverlayContainer {
                KruzSplashOverlay(onFinished = { showColdLaunchSplash = false })
                }
            }
            }
        }
    }
}

@Composable
private fun BoxScope.KruzToastBanner(
    visible: Boolean,
    text: String,
    brandColor: Color,
    bottomNavVisible: Boolean,
    hasMiniSpace: Boolean,
    autoHideChrome: Boolean,
    chromeHideRatio: Float,
    onDismiss: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(170)) + slideInVertically(tween(200)) { it / 2 },
        exit = fadeOut(tween(150)) + slideOutVertically(tween(170)) { it / 2 },
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .kruzImeNavPadding()
            .padding(horizontal = 16.dp)
            .graphicsLayer {
                val visibleRatio = if (bottomNavVisible) (if (autoHideChrome) (1f - chromeHideRatio) else 1f) else 0f
                val baseNavPx = (60.dp + if (hasMiniSpace) 58.dp else 0.dp).toPx()
                translationY = -(baseNavPx * visibleRatio + 12.dp.toPx())
            },
    ) {
        if (text.isNotBlank()) {
            Row(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF1A1B20))
                    .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(14.dp))
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    KruzIcons.CheckCircleFill,
                    contentDescription = null,
                    tint = brandColor,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text,
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
