package com.kruz.app.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.data.DeviceMediaEntry
import com.kruz.app.data.DeviceMediaThumb
import com.kruz.app.data.KruzDeviceGallery
import com.kruz.app.model.CommunityItem
import com.kruz.app.model.DraftThreadItemPayload
import com.kruz.app.model.PostDraftItem
import com.kruz.app.model.PostMediaItem
import com.kruz.app.model.PulsePostItem
import com.kruz.app.model.QuotedPostSnapshot
import com.kruz.app.model.ScheduledPostItem
import com.kruz.app.ui.components.KruzAffiliateBadge
import com.kruz.app.ui.components.KruzAvatar
import com.kruz.app.ui.components.KruzCameraController
import com.kruz.app.ui.components.KruzCenteredFeedContainer
import com.kruz.app.ui.components.KruzDraggableSheet
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.KruzLiveCameraView
import com.kruz.app.ui.components.KruzMediaEditToolbar
import com.kruz.app.ui.components.KruzLinkPreview
import com.kruz.app.ui.components.KruzLinkPreviewCard
import com.kruz.app.ui.components.KruzMediaGrid
import com.kruz.app.ui.components.kruzExtractFirstUrl
import com.kruz.app.ui.components.kruzShouldAutoFetchPreview
import com.kruz.app.ui.components.KruzMediaImage
import com.kruz.app.ui.components.KruzVideoPlayer
import com.kruz.app.ui.components.kruzFilterScrimColor
import com.kruz.app.ui.components.trimMp4Video
import com.kruz.app.ui.components.KruzMentionSuggestions
import com.kruz.app.ui.components.KruzScheduledPostCard
import com.kruz.app.ui.components.KruzSwitch
import com.kruz.app.ui.components.VerifiedBadge
import com.kruz.app.ui.components.activeMentionQuery
import com.kruz.app.ui.components.insertAtCursor
import com.kruz.app.ui.components.insertMentionHandle
import com.kruz.app.ui.components.kruzImeNavPadding
import com.kruz.app.ui.components.textFieldValueAtEnd
import com.kruz.app.ui.components.withInsertedMention
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.launch

private val REEL_SOUNDS = listOf(
    "Original audio",
    "Ambient Lo-Fi",
    "Afro Instrumental",
)

private data class ReplyPolicyOption(
    val key: String,
    val title: String,
    val controlLabel: String,
    val icon: ImageVector,
)

private val REPLY_POLICY_OPTIONS = listOf(
    ReplyPolicyOption("everyone", "Everyone", "Everyone can reply", KruzIcons.Globe),
    ReplyPolicyOption("following", "Accounts you follow", "Accounts you follow can reply", KruzIcons.Users),
    ReplyPolicyOption("verified", "Verified accounts", "Only verified accounts can reply", KruzIcons.SealCheckFill),
    ReplyPolicyOption("mentions", "Only accounts you mention", "Only accounts you mention can reply", KruzIcons.At),
)

private val SCHEDULE_MINUTES = listOf("00", "05", "10", "15", "20", "25", "30", "35", "40", "45", "50", "55")

/** Returns the next 7 calendar days starting Today (offset 0..6), including weekends. */
private fun buildScheduleDayOptions(): List<Pair<String, Int>> {
    val labelFmt = java.text.SimpleDateFormat("EEE, MMM d", java.util.Locale.US)
    val base = java.util.Calendar.getInstance()
    return (0..6).map { offset ->
        val label = when (offset) {
            0 -> "Today"
            1 -> "Tomorrow"
            else -> {
                val c = base.clone() as java.util.Calendar
                c.add(java.util.Calendar.DAY_OF_YEAR, offset)
                labelFmt.format(c.time)
            }
        }
        label to offset
    }
}

private data class ScheduleTarget(
    val preview: String,
    val isoUtc: String,
    val rolledToNextDay: Boolean,
)

/**
 * Computes BOTH the human-readable preview AND the UTC ISO string from the exact same Calendar
 * instance so the displayed time never disagrees with what is sent to Supabase.
 */
private fun computeScheduleTarget(dayOffset: Int, hour12: Int, minIdx: Int, amPm: String): ScheduleTarget {
    val now = java.util.Calendar.getInstance()
    val cal = (now.clone() as java.util.Calendar).apply {
        set(java.util.Calendar.SECOND, 0)
        set(java.util.Calendar.MILLISECOND, 0)
        add(java.util.Calendar.DAY_OF_YEAR, dayOffset.coerceIn(0, 30))
        val hour24 = when {
            amPm == "AM" && hour12 == 12 -> 0
            amPm == "PM" && hour12 != 12 -> hour12 + 12
            else -> hour12
        }
        val min = SCHEDULE_MINUTES.getOrElse(minIdx) { "00" }.toIntOrNull() ?: 0
        set(java.util.Calendar.HOUR_OF_DAY, hour24)
        set(java.util.Calendar.MINUTE, min)
    }
    var rolled = false
    if (cal.timeInMillis <= System.currentTimeMillis() + 60_000L) {
        cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
        rolled = true
    }
    val tomorrow = (now.clone() as java.util.Calendar).apply { add(java.util.Calendar.DAY_OF_YEAR, 1) }
    val timeStr = java.text.SimpleDateFormat("h:mm a", java.util.Locale.US).format(cal.time)
    val sameDay = { a: java.util.Calendar, b: java.util.Calendar ->
        a.get(java.util.Calendar.YEAR) == b.get(java.util.Calendar.YEAR) &&
            a.get(java.util.Calendar.DAY_OF_YEAR) == b.get(java.util.Calendar.DAY_OF_YEAR)
    }
    val preview = when {
        sameDay(cal, now) -> "Today, $timeStr"
        sameDay(cal, tomorrow) -> "Tomorrow, $timeStr"
        else -> java.text.SimpleDateFormat("EEE, MMM d · h:mm a", java.util.Locale.US).format(cal.time)
    }
    val isoUtc = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
        timeZone = java.util.TimeZone.getTimeZone("UTC")
    }.format(cal.time)
    return ScheduleTarget(preview = preview, isoUtc = isoUtc, rolledToNextDay = rolled)
}

private fun formatUtcIsoReadable(iso: String?): String {
    if (iso.isNullOrBlank()) return "Scheduled"
    val patterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSSSSXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
    )
    for (pat in patterns) {
        val parsed = runCatching {
            java.text.SimpleDateFormat(pat, java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }.parse(iso)
        }.getOrNull()
        if (parsed != null) {
            return java.text.SimpleDateFormat("EEE, MMM d · h:mm a", java.util.Locale.US).format(parsed)
        }
    }
    return iso.take(16).replace('T', ' ')
}

private fun futureHoursIsoUtc(hoursAhead: Int): String =
    java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
        timeZone = java.util.TimeZone.getTimeZone("UTC")
    }.format(java.util.Date(System.currentTimeMillis() + hoursAhead * 3_600_000L))

data class ComposeThreadEntry(
    val text: String,
    @DrawableRes val mediaRes: Int? = null,
    val mediaItems: List<PostMediaItem> = emptyList(),
) {
    val resolvedMedia: List<PostMediaItem>
        get() = if (mediaItems.isNotEmpty()) mediaItems else mediaRes?.let { listOf(PostMediaItem(it)) } ?: emptyList()
}

data class ComposeDraftScheduleConfig(
    val savedDrafts: List<PostDraftItem> = emptyList(),
    val scheduledPosts: List<ScheduledPostItem> = emptyList(),
    val initialDraft: PostDraftItem? = null,
    val initialScheduledPost: ScheduledPostItem? = null,
    val initialShowDraftsSheet: Boolean = false,
    val initialDraftsTab: Int = 0,
    val userName: String = "",
    val userAvatarUrl: String? = null,
    val userIsSquare: Boolean = false,
    val userVerified: Boolean = false,
    val userIsOrg: Boolean = false,
    val userIsGov: Boolean = false,
    val userAffiliatedOrg: String? = null,
    val userAffiliatedOrgAvatarUrl: String? = null,
    val onSaveDraft: (
        draftId: String?,
        kind: String,
        title: String?,
        body: String,
        communitySlug: String?,
        flair: String?,
        replyPolicy: String,
        mediaItems: List<PostMediaItem>,
        threadItems: List<ComposeThreadEntry>,
        reminderAtIso: String?,
        linkPreview: KruzLinkPreview?,
        onSaved: (PostDraftItem) -> Unit,
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _, _, _ -> },
    val onDeleteDraft: (String) -> Unit = {},
    val onToggleDraftReminder: (PostDraftItem, String?) -> Unit = { _, _ -> },
    val onSchedulePost: (
        kind: String,
        title: String?,
        body: String,
        communitySlug: String?,
        flair: String?,
        replyPolicy: String,
        mediaItems: List<PostMediaItem>,
        threadItems: List<ComposeThreadEntry>,
        scheduledForIso: String,
        whenLabel: String,
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    val onUpdateScheduledPost: (
        postId: String,
        kind: String,
        title: String?,
        body: String,
        communitySlug: String?,
        flair: String?,
        replyPolicy: String,
        mediaItems: List<PostMediaItem>,
        linkPreview: KruzLinkPreview?,
        clearLinkPreview: Boolean,
        scheduledForIso: String,
        whenLabel: String,
        threadItems: List<ComposeThreadEntry>?,
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _, _, _, _ -> },
    val onReschedulePost: (postId: String, scheduledForIso: String, whenLabel: String) -> Unit = { _, _, _ -> },
    val onPublishScheduledNow: (String) -> Unit = {},
    val onDeleteScheduledPost: (String) -> Unit = {},
)

private data class ComposeThreadDraft(
    val id: String,
    val field: TextFieldValue = TextFieldValue(""),
    val mediaItems: List<PostMediaItem> = emptyList(),
) {
    val text: String get() = this.field.text
}

private val RICH_INPUT_REGEX = Regex("(^|[\\s(\\[\"'])(([@#])[A-Za-z0-9_]{1,32})")

private fun richInputTransformation(brandColor: Color): VisualTransformation = VisualTransformation { raw ->
    val sanitized = com.kruz.app.ui.components.sanitizeCustomEmojisForPlainText(raw.text)
    val annotated = buildAnnotatedString {
        append(sanitized)
        RICH_INPUT_REGEX.findAll(sanitized).forEach { m ->
            val g = m.groups[2] ?: return@forEach
            addStyle(
                SpanStyle(color = brandColor, fontWeight = FontWeight.SemiBold),
                start = g.range.first,
                end = g.range.last + 1,
            )
        }
    }
    val offsetMapping = if (sanitized.length == raw.text.length) OffsetMapping.Identity else object : OffsetMapping {
        override fun originalToTransformed(offset: Int): Int = offset.coerceIn(0, sanitized.length)
        override fun transformedToOriginal(offset: Int): Int = offset.coerceIn(0, raw.text.length)
    }
    TransformedText(annotated, offsetMapping)
}

private fun formatPollDuration(days: Int, hours: Int, minutes: Int): String = buildList {
    if (days > 0) add("${days}d")
    if (hours > 0) add("${hours}h")
    if (minutes > 0 || isEmpty()) add("${minutes}m")
}.joinToString(" ")

/** Clean X-style Post / Quote / Reel / Squad composer with Who-can-reply sheet, real Poll length, Schedule sheet & @mentions. */
@Composable
fun ComposeScreen(
    campus: String,
    initialMode: String = "Post",
    communities: List<CommunityItem> = emptyList(),
    initialMediaRes: Int? = null,
    initialThreadDrafts: List<ComposeThreadEntry>? = null,
    quotedPost: PulsePostItem? = null,
    userHandle: String = "",
    @DrawableRes userAvatarRes: Int? = null,
    onCreatePulse: (
        body: String,
        mediaRes: Int?,
        pollOptions: List<String>,
        extraThreadReplies: List<ComposeThreadEntry>,
        quotedSnapshot: QuotedPostSnapshot?,
        mediaItems: List<PostMediaItem>,
        linkPreview: KruzLinkPreview?,
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    onCreateReel: (caption: String, sound: String, isLivePk: Boolean, videoUri: String?) -> Unit = { _, _, _, _ -> },
    onCreateSquad: (title: String, body: String, mask: Boolean, media: List<PostMediaItem>, slug: String, flair: String?, flairId: String?, linkPreview: KruzLinkPreview?) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onOpenCreateSpace: (() -> Unit)? = null,
    draftConfig: ComposeDraftScheduleConfig = ComposeDraftScheduleConfig(),
    onToast: (String) -> Unit = {},
    onClose: () -> Unit,
) {
    val savedDrafts = draftConfig.savedDrafts
    val scheduledPosts = draftConfig.scheduledPosts
    val initialDraft = draftConfig.initialDraft
    val initialScheduledPost = draftConfig.initialScheduledPost
    val initialShowDraftsSheet = draftConfig.initialShowDraftsSheet
    val initialDraftsTab = draftConfig.initialDraftsTab
    val onSaveDraft = draftConfig.onSaveDraft
    val onDeleteDraft = draftConfig.onDeleteDraft
    val onToggleDraftReminder = draftConfig.onToggleDraftReminder
    val onSchedulePost = draftConfig.onSchedulePost
    val onUpdateScheduledPost = draftConfig.onUpdateScheduledPost
    val onReschedulePost = draftConfig.onReschedulePost
    val onPublishScheduledNow = draftConfig.onPublishScheduledNow
    val onDeleteScheduledPost = draftConfig.onDeleteScheduledPost

    val p = LocalKruzPalette.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val selfInitials = userHandle.trim().take(2).uppercase().ifBlank { "K" }
    var activeDraftId by remember(initialDraft?.id) { mutableStateOf(initialDraft?.id) }
    var activeDraftReminderIso by remember(initialDraft?.id) { mutableStateOf(initialDraft?.reminderAt) }
    var editingScheduledId by remember(initialScheduledPost?.id) { mutableStateOf(initialScheduledPost?.id) }
    var hadInitialScheduledLinkPreview by remember(initialScheduledPost?.id) { mutableStateOf(initialScheduledPost?.linkPreview != null) }
    var mode by remember(initialDraft?.id, initialScheduledPost?.id, initialMode, quotedPost?.id) {
        mutableStateOf(
            when {
                quotedPost != null -> "Post"
                initialScheduledPost != null -> when (initialScheduledPost.kind.lowercase()) {
                    "squad" -> "Squad"
                    "reel" -> "Reel"
                    else -> "Post"
                }
                initialDraft != null -> when (initialDraft.kind.lowercase()) {
                    "squad" -> "Squad"
                    "reel" -> "Reel"
                    else -> "Post"
                }
                else -> initialMode
            },
        )
    }
    var replyPolicyKey by remember(initialDraft?.id, initialScheduledPost?.id) {
        mutableStateOf(
            PostDraftItem.normalizeDraftReplyPolicy(initialScheduledPost?.replyPolicy ?: initialDraft?.replyPolicy),
        )
    }
    var showReplyPolicySheet by remember { mutableStateOf(false) }

    var threadItems by remember(initialMediaRes, initialThreadDrafts, initialDraft?.id, initialScheduledPost?.id) {
        mutableStateOf(
            when {
                initialScheduledPost != null && initialScheduledPost.kind.lowercase() !in setOf("squad", "reel") -> {
                    val videoExt = Regex("\\.(mp4|mov|webm|mkv|m4v)(\\?|$)", RegexOption.IGNORE_CASE)
                    if (initialScheduledPost.threadItems.isNotEmpty()) {
                        initialScheduledPost.threadItems.mapIndexed { idx, it ->
                            ComposeThreadDraft(
                                it.id?.takeIf { id -> id.isNotBlank() } ?: "t-sch-$idx",
                                textFieldValueAtEnd(it.body),
                                it.mediaUrls.map { u -> PostMediaItem(url = u, isVideo = videoExt.containsMatchIn(u)) },
                            )
                        }
                    } else {
                        listOf(
                            ComposeThreadDraft(
                                initialScheduledPost.id.ifBlank { "t-sch-0" },
                                textFieldValueAtEnd(initialScheduledPost.body),
                                initialScheduledPost.resolvedMediaItems,
                            ),
                        )
                    }
                }
                initialDraft != null && initialDraft.kind.lowercase() == "pulse" -> {
                    val items = initialDraft.threadItems
                    if (items.isNotEmpty()) {
                        items.mapIndexed { i, item ->
                            ComposeThreadDraft(
                                "t-$i",
                                textFieldValueAtEnd(item.body),
                                item.mediaUrls.map { PostMediaItem(url = it, isVideo = Regex("\\.(mp4|mov|webm|mkv|m4v)(\\?|$)", RegexOption.IGNORE_CASE).containsMatchIn(it)) },
                            )
                        }
                    } else {
                        listOf(
                            ComposeThreadDraft(
                                "t-0",
                                textFieldValueAtEnd(initialDraft.body),
                                initialDraft.mediaUrls.map { PostMediaItem(url = it, isVideo = Regex("\\.(mp4|mov|webm|mkv|m4v)(\\?|$)", RegexOption.IGNORE_CASE).containsMatchIn(it)) },
                            ),
                        )
                    }
                }
                !initialThreadDrafts.isNullOrEmpty() -> {
                    initialThreadDrafts.mapIndexed { i, e -> ComposeThreadDraft("t-$i", textFieldValueAtEnd(e.text), e.resolvedMedia) }
                }
                else -> {
                    listOf(ComposeThreadDraft("t-0", TextFieldValue(""), initialMediaRes?.let { listOf(PostMediaItem(it)) } ?: emptyList()))
                }
            },
        )
    }
    var activeThreadIdx by remember(initialThreadDrafts, initialDraft?.id, initialScheduledPost?.id) { mutableIntStateOf(0) }
    var title by remember(initialDraft?.id, initialScheduledPost?.id) {
        mutableStateOf(
            when {
                initialScheduledPost?.kind.equals("squad", ignoreCase = true) -> initialScheduledPost?.title.orEmpty()
                initialDraft?.kind.equals("squad", ignoreCase = true) -> initialDraft?.title.orEmpty()
                else -> ""
            },
        )
    }
    var squadBodyField by remember(initialDraft?.id, initialScheduledPost?.id) {
        mutableStateOf(
            when {
                initialScheduledPost?.kind.equals("squad", ignoreCase = true) -> textFieldValueAtEnd(initialScheduledPost?.body.orEmpty())
                initialDraft?.kind.equals("squad", ignoreCase = true) -> textFieldValueAtEnd(initialDraft?.body.orEmpty())
                else -> TextFieldValue("")
            },
        )
    }
    val squadBody = squadBodyField.text
    var linkPreview by remember(initialDraft?.id, initialScheduledPost?.id) {
        mutableStateOf<KruzLinkPreview?>(initialScheduledPost?.linkPreview)
    }
    var dismissedPreviewUrls by remember(initialDraft?.id, initialScheduledPost?.id) { mutableStateOf<Set<String>>(emptySet()) }
    var fetchingLinkPreview by remember(initialDraft?.id, initialScheduledPost?.id) { mutableStateOf(false) }

    val previewSourceText = when (mode) {
        "Post" -> threadItems.firstOrNull()?.text.orEmpty()
        "Squad" -> squadBody
        else -> ""
    }
    LaunchedEffect(mode, previewSourceText, dismissedPreviewUrls, quotedPost != null) {
        if (mode == "Reel" || (mode == "Post" && quotedPost != null)) return@LaunchedEffect
        val detected = kruzExtractFirstUrl(previewSourceText) ?: return@LaunchedEffect
        if (!kruzShouldAutoFetchPreview(detected)) return@LaunchedEffect
        if (detected in dismissedPreviewUrls) return@LaunchedEffect
        if (linkPreview?.url == detected) return@LaunchedEffect
        kotlinx.coroutines.delay(300)
        fetchingLinkPreview = true
        val fetched = com.kruz.app.data.KruzSupabaseClient.fetchLinkPreview(detected)
        fetchingLinkPreview = false
        if (fetched != null) linkPreview = fetched
    }
    var selectedCommunitySlug by remember(communities, initialDraft?.id, initialScheduledPost?.id) {
        mutableStateOf(
            initialScheduledPost?.communitySlug?.takeIf { it.isNotBlank() }
                ?: initialDraft?.communitySlug?.takeIf { it.isNotBlank() }
                ?: communities.firstOrNull()?.slug
                ?: "k/general",
        )
    }
    var communityFlairs by remember { mutableStateOf<List<com.kruz.app.model.CommunityFlairItem>>(emptyList()) }
    var commRequireFlair by remember { mutableStateOf(false) }
    var commIsAdmin by remember { mutableStateOf(false) }
    var selectedFlair by remember(initialDraft?.id, initialScheduledPost?.id) { mutableStateOf<com.kruz.app.model.CommunityFlairItem?>(null) }
    var selectedFlairName by remember(initialDraft?.id, initialScheduledPost?.id) { mutableStateOf(initialScheduledPost?.flair ?: initialDraft?.flair) }
    var selectedFlairId by remember(initialDraft?.id, initialScheduledPost?.id) { mutableStateOf(initialScheduledPost?.flairId ?: initialDraft?.flairId) }
    var showFlairPicker by remember { mutableStateOf(false) }
    var showManageFlairsInCompose by remember { mutableStateOf(false) }

    LaunchedEffect(mode, selectedCommunitySlug) {
        if (mode == "Squad" && selectedCommunitySlug.isNotBlank()) {
            val res = com.kruz.app.data.KruzSupabaseClient.listCommunityFlairs(selectedCommunitySlug).getOrNull()
            if (res != null) {
                communityFlairs = res.flairs
                commRequireFlair = res.requirePostFlair
                commIsAdmin = res.isAdmin
                val matched = res.flairs.firstOrNull { it.id == selectedFlairId }
                    ?: res.flairs.firstOrNull { !selectedFlairName.isNullOrBlank() && it.name.equals(selectedFlairName, ignoreCase = true) }
                if (matched != null && (!matched.modOnly || res.isAdmin)) {
                    selectedFlair = matched
                    selectedFlairId = matched.id
                    selectedFlairName = matched.name
                } else if (selectedFlair?.communitySlug?.equals(selectedCommunitySlug, ignoreCase = true) != true) {
                    selectedFlair = null
                    selectedFlairId = null
                    selectedFlairName = null
                }
            }
        }
    }
    var squadMedia by remember(initialDraft?.id, initialScheduledPost?.id) {
        mutableStateOf<List<PostMediaItem>>(
            when {
                initialScheduledPost?.kind.equals("squad", ignoreCase = true) -> initialScheduledPost?.resolvedMediaItems.orEmpty()
                initialDraft?.kind.equals("squad", ignoreCase = true) -> initialDraft?.mediaUrls.orEmpty().map {
                    PostMediaItem(url = it, isVideo = Regex("\\.(mp4|mov|webm|mkv|m4v)(\\?|$)", RegexOption.IGNORE_CASE).containsMatchIn(it))
                }
                else -> emptyList()
            },
        )
    }
    var maskMode by remember(initialScheduledPost?.id) { mutableStateOf(initialScheduledPost?.anonymousMask == true) }
    var showGallery by remember { mutableStateOf(false) }
    var showArCamera by remember { mutableStateOf(false) }
    var galleryTab by remember { mutableStateOf("photos") } // "photos" | "videos"
    var recentPhotos by remember { mutableStateOf<List<DeviceMediaEntry>>(emptyList()) }
    var recentVideos by remember { mutableStateOf<List<DeviceMediaEntry>>(emptyList()) }
    var hasPhotoPerm by remember { mutableStateOf(KruzDeviceGallery.hasMediaReadPermission(ctx, wantVideo = false)) }
    var hasVideoPerm by remember { mutableStateOf(KruzDeviceGallery.hasMediaReadPermission(ctx, wantVideo = true)) }
    var reelVideoUri by remember(initialDraft?.id, initialScheduledPost?.id) {
        mutableStateOf(
            when {
                initialScheduledPost?.kind.equals("reel", ignoreCase = true) ->
                    initialScheduledPost?.resolvedMediaItems?.firstOrNull()?.url?.let { runCatching { Uri.parse(it) }.getOrNull() }
                initialDraft?.kind.equals("reel", ignoreCase = true) ->
                    initialDraft?.mediaUrls?.firstOrNull()?.let { runCatching { Uri.parse(it) }.getOrNull() }
                else -> null
            },
        )
    }

    val mediaPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasPhotoPerm = KruzDeviceGallery.hasMediaReadPermission(ctx, wantVideo = false)
        hasVideoPerm = KruzDeviceGallery.hasMediaReadPermission(ctx, wantVideo = true)
    }

    LaunchedEffect(showGallery, galleryTab, hasPhotoPerm, hasVideoPerm) {
        if (!showGallery) return@LaunchedEffect
        if (galleryTab == "photos" && hasPhotoPerm) {
            recentPhotos = KruzDeviceGallery.queryRecentPhotos(ctx, 24)
        } else if (galleryTab == "videos" && hasVideoPerm) {
            recentVideos = KruzDeviceGallery.queryRecentVideos(ctx, 24)
        }
    }

    // Real X-style Poll state
    var addPoll by remember { mutableStateOf(false) }
    var pollOpts by remember { mutableStateOf(listOf("", "")) }
    var pollDays by remember { mutableIntStateOf(1) }
    var pollHours by remember { mutableIntStateOf(0) }
    var pollMinutes by remember { mutableIntStateOf(0) }

    // Real X-style Schedule state
    var showScheduleSheet by remember { mutableStateOf(false) }
    var schedDayIdx by remember { mutableIntStateOf(1) }
    var schedHour by remember { mutableIntStateOf(9) }
    var schedMinIdx by remember { mutableIntStateOf(0) }
    var schedAmPm by remember { mutableStateOf("AM") }
    var scheduledLabel by remember(initialScheduledPost?.id) {
        mutableStateOf<String?>(initialScheduledPost?.scheduledFor?.takeIf { it.isNotBlank() }?.let { formatUtcIsoReadable(it) })
    }
    var scheduledIsoUtc by remember(initialScheduledPost?.id) {
        mutableStateOf<String?>(initialScheduledPost?.scheduledFor?.takeIf { it.isNotBlank() })
    }
    var reschedulingTargetId by remember { mutableStateOf<String?>(null) }

    var locationTag by remember { mutableStateOf<String?>(null) }
    var gifEmojiTab by remember { mutableStateOf<String?>(null) }
    var localDrafts by remember(savedDrafts) { mutableStateOf(savedDrafts) }
    var localScheduledPosts by remember(scheduledPosts) { mutableStateOf(scheduledPosts) }
    var showDrafts by remember(initialShowDraftsSheet) { mutableStateOf(initialShowDraftsSheet) }
    var draftsTab by remember(initialDraftsTab) { mutableIntStateOf(initialDraftsTab) } // 0 = Drafts, 1 = Scheduled

    // Reel capture & pre-post edit state
    var soundIdx by remember(initialScheduledPost?.id) {
        val st = initialScheduledPost?.soundTitle
        val idx = if (!st.isNullOrBlank()) REEL_SOUNDS.indexOfFirst { it.equals(st, ignoreCase = true) } else -1
        mutableIntStateOf(if (idx >= 0) idx else 0)
    }
    var frontCamera by remember { mutableStateOf(false) }
    var reelReady by remember(initialDraft?.id, initialScheduledPost?.id) {
        mutableStateOf(
            (initialScheduledPost?.kind.equals("reel", ignoreCase = true)) ||
                (initialDraft?.kind.equals("reel", ignoreCase = true) && reelVideoUri != null),
        )
    }
    var reelCaption by remember(initialDraft?.id, initialScheduledPost?.id) {
        mutableStateOf(
            when {
                initialScheduledPost?.kind.equals("reel", ignoreCase = true) -> initialScheduledPost?.body.orEmpty()
                initialDraft?.kind.equals("reel", ignoreCase = true) -> initialDraft?.body.orEmpty()
                else -> ""
            },
        )
    }
    var reelLivePk by remember { mutableStateOf(false) }
    val reelCamController = remember { KruzCameraController() }
    var reelRecording by remember { mutableStateOf(false) }
    var reelRecSecs by remember { mutableIntStateOf(0) }
    var reelShowEditor by remember { mutableStateOf(false) }
    var reelFilter by remember { mutableStateOf("Original") }
    var reelMute by remember { mutableStateOf(false) }
    var reelSpeed by remember { mutableFloatStateOf(1f) }
    var reelDurMs by remember { mutableLongStateOf(0L) }
    var reelTrimStart by remember { mutableFloatStateOf(0f) }
    var reelTrimEnd by remember { mutableFloatStateOf(1f) }
    var reelSeekMs by remember { mutableStateOf<Long?>(null) }
    var reelSeekNonce by remember { mutableIntStateOf(0) }
    var reelExporting by remember { mutableStateOf(false) }

    val reelMicLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (mode == "Reel" && !reelRecording && reelVideoUri == null) {
            reelCamController.startVideoRecording(
                ctx,
                onStarted = { reelRecording = true },
                onError = { onToast(it) },
            )
        }
    }

    LaunchedEffect(reelRecording) {
        if (!reelRecording) {
            reelRecSecs = 0
            return@LaunchedEffect
        }
        reelRecSecs = 0
        while (reelRecording && reelRecSecs < 60) {
            kotlinx.coroutines.delay(1000)
            reelRecSecs += 1
        }
        if (reelRecording) {
            reelRecording = false
            reelCamController.stopVideoRecording { file ->
                if (file != null) {
                    reelVideoUri = Uri.fromFile(file)
                    reelReady = true
                } else {
                    onToast("Could not save video. Please try again.")
                }
            }
        }
    }

    val safeActiveIdx = activeThreadIdx.coerceIn(0, threadItems.lastIndex)
    val mainItem = threadItems.first()
    val activeItem = threadItems[safeActiveIdx]

    val photoMultiPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(4)) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        if (mode == "Post") {
            val existing = threadItems[safeActiveIdx].mediaItems.filterNot { it.isVideo }
            val merged = (existing + uris.map { PostMediaItem(url = it.toString(), isVideo = false) })
                .distinctBy { it.url ?: it.resId }
                .take(4)
            threadItems = threadItems.mapIndexed { i, old -> if (i == safeActiveIdx) old.copy(mediaItems = merged) else old }
            if (safeActiveIdx == 0 && merged.isNotEmpty()) addPoll = false
        } else {
            val existing = squadMedia.filterNot { it.isVideo }
            squadMedia = (existing + uris.map { PostMediaItem(url = it.toString(), isVideo = false) })
                .distinctBy { it.url ?: it.resId }
                .take(4)
        }
    }

    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val dur = KruzDeviceGallery.resolveVideoDurationLabel(ctx, uri)
            val clip = PostMediaItem(url = uri.toString(), isVideo = true, durationLabel = dur)
            if (mode == "Reel") {
                reelVideoUri = uri
                reelReady = true
            } else if (mode == "Post") {
                threadItems = threadItems.mapIndexed { i, old -> if (i == safeActiveIdx) old.copy(mediaItems = listOf(clip)) else old }
                if (safeActiveIdx == 0) addPoll = false
                showGallery = false
            } else {
                squadMedia = listOf(clip)
                showGallery = false
            }
        }
    }
    val mainText = mainItem.text
    val currentText = activeItem.text
    val mentionQuery = if (mode == "Post") activeMentionQuery(activeItem.field) else if (mode == "Squad") activeMentionQuery(squadBodyField) else null
    val activePolicy = REPLY_POLICY_OPTIONS.firstOrNull { it.key == replyPolicyKey } ?: REPLY_POLICY_OPTIONS.first()

    val needsRequiredFlair = mode == "Squad" && commRequireFlair && !maskMode && selectedFlairId == null && selectedFlairName.isNullOrBlank() && communityFlairs.any { !it.modOnly || commIsAdmin }
    val canSubmit = when (mode) {
        "Squad" -> title.isNotBlank() && !needsRequiredFlair
        "Reel" -> true
        else -> (threadItems.any { it.text.isNotBlank() || it.mediaItems.isNotEmpty() } || quotedPost != null) && threadItems.all { it.text.length <= 280 }
    }
    val charCount = activeItem.text.length
    val charRatio = (charCount.toFloat() / 280f).coerceIn(0f, 1f)
    val ringColor = if (charCount > 280) p.crimson else if (charCount > 240) p.amber else p.brand
    val richTrans = remember(p.brand) { richInputTransformation(p.brand) }

    var showUnsavedDialog by remember { mutableStateOf(false) }

    val currentSnapshot = remember(
        mode,
        threadItems,
        title,
        squadBodyField,
        squadMedia,
        selectedCommunitySlug,
        selectedFlairName,
        maskMode,
        reelCaption,
        reelVideoUri,
        replyPolicyKey,
        scheduledIsoUtc,
        linkPreview,
    ) {
        buildString {
            append(mode).append('|')
            append(title).append('|')
            append(squadBodyField.text).append('|')
            append(squadMedia.mapNotNull { it.url }.joinToString(",")).append('|')
            append(selectedCommunitySlug).append('|')
            append(selectedFlairName.orEmpty()).append('|')
            append(maskMode).append('|')
            append(reelCaption).append('|')
            append(reelVideoUri?.toString().orEmpty()).append('|')
            append(replyPolicyKey).append('|')
            append(scheduledIsoUtc.orEmpty()).append('|')
            append(linkPreview?.url.orEmpty()).append('|')
            threadItems.forEach { itItem ->
                append(itItem.text).append(':').append(itItem.mediaItems.mapNotNull { m -> m.url }.joinToString(",")).append(';')
            }
        }
    }
    val initialSnapshot = remember(initialDraft?.id, initialScheduledPost?.id) { currentSnapshot }
    val isDirty = currentSnapshot != initialSnapshot

    val requestClose: () -> Unit = {
        if (!isDirty) onClose() else showUnsavedDialog = true
    }

    BackHandler(enabled = true) {
        when {
            showUnsavedDialog -> showUnsavedDialog = false
            showReplyPolicySheet -> showReplyPolicySheet = false
            showScheduleSheet -> showScheduleSheet = false
            showDrafts -> showDrafts = false
            else -> requestClose()
        }
    }

    fun saveCurrentModeAsDraft(reminderIso: String? = activeDraftReminderIso) {
        val kindStr = when (mode) {
            "Squad" -> "squad"
            "Reel" -> "reel"
            else -> "pulse"
        }
        val draftTitle = if (mode == "Squad") title.trim().ifBlank { null } else null
        val draftBody = when (mode) {
            "Squad" -> squadBody.trim()
            "Reel" -> reelCaption.trim()
            else -> mainText.trim()
        }
        val draftMedia = when (mode) {
            "Squad" -> squadMedia
            "Reel" -> listOfNotNull(reelVideoUri?.toString()?.let { PostMediaItem(url = it, isVideo = true) })
            else -> mainItem.mediaItems
        }
        val draftThreads = if (mode == "Post") {
            threadItems.map { ComposeThreadEntry(it.text.trim(), it.mediaItems.firstOrNull()?.resId, it.mediaItems) }
        } else emptyList()

        val tempId = activeDraftId ?: "draft-${System.currentTimeMillis()}"
        val optimistic = PostDraftItem(
            id = tempId,
            kind = kindStr,
            title = draftTitle,
            body = draftBody,
            communitySlug = if (mode == "Squad") selectedCommunitySlug else null,
            flair = if (mode == "Squad") (if (maskMode && selectedFlairName.isNullOrBlank()) "Anonymous" else selectedFlairName) else null,
            flairId = if (mode == "Squad") selectedFlairId else null,
            replyPolicy = PostDraftItem.normalizeDraftReplyPolicy(replyPolicyKey),
            mediaUrls = draftMedia.mapNotNull { it.url },
            threadItems = draftThreads.map { DraftThreadItemPayload(it.text, it.resolvedMedia.mapNotNull { m -> m.url }) },
            linkPreview = if (mode != "Reel") linkPreview else null,
            reminderAt = reminderIso,
            reminderEnabled = !reminderIso.isNullOrBlank(),
            updatedAt = futureHoursIsoUtc(0),
        )
        localDrafts = listOf(optimistic) + localDrafts.filterNot { it.id == tempId || it.id == activeDraftId }
        onSaveDraft(
            activeDraftId,
            kindStr,
            draftTitle,
            draftBody,
            if (mode == "Squad") selectedCommunitySlug else null,
            if (mode == "Squad") selectedFlairName else null,
            PostDraftItem.normalizeDraftReplyPolicy(replyPolicyKey),
            draftMedia,
            draftThreads,
            reminderIso,
            if (mode != "Reel") linkPreview else null,
        ) { saved ->
            activeDraftId = saved.id
            activeDraftReminderIso = saved.reminderAt
            localDrafts = listOf(saved) + localDrafts.filterNot { it.id == tempId || it.id == saved.id }
        }
        onToast("Saved to Drafts")
    }

    fun loadDraftIntoComposer(d: PostDraftItem) {
        activeDraftId = d.id
        activeDraftReminderIso = d.reminderAt
        linkPreview = d.linkPreview
        replyPolicyKey = PostDraftItem.normalizeDraftReplyPolicy(d.replyPolicy)
        scheduledLabel = null
        scheduledIsoUtc = null
        when (d.kind.lowercase()) {
            "squad" -> {
                mode = "Squad"
                title = d.title.orEmpty()
                squadBodyField = textFieldValueAtEnd(d.body)
                if (!d.communitySlug.isNullOrBlank()) selectedCommunitySlug = d.communitySlug
                selectedFlairName = d.flair
                selectedFlairId = d.flairId
                squadMedia = d.mediaUrls.map {
                    PostMediaItem(url = it, isVideo = Regex("\\.(mp4|mov|webm|mkv|m4v)(\\?|$)", RegexOption.IGNORE_CASE).containsMatchIn(it))
                }
            }
            "reel" -> {
                mode = "Reel"
                reelCaption = d.body
                reelVideoUri = d.mediaUrls.firstOrNull()?.let { runCatching { Uri.parse(it) }.getOrNull() }
                reelReady = reelVideoUri != null
            }
            else -> {
                mode = "Post"
                val loadedThreads = if (d.threadItems.isNotEmpty()) {
                    d.threadItems.mapIndexed { i, t ->
                        ComposeThreadDraft(
                            "t-d-$i",
                            textFieldValueAtEnd(t.body),
                            t.mediaUrls.map { PostMediaItem(url = it, isVideo = Regex("\\.(mp4|mov|webm|mkv|m4v)(\\?|$)", RegexOption.IGNORE_CASE).containsMatchIn(it)) },
                        )
                    }
                } else {
                    listOf(
                        ComposeThreadDraft(
                            "t-d-0",
                            textFieldValueAtEnd(d.body),
                            d.mediaUrls.map { PostMediaItem(url = it, isVideo = Regex("\\.(mp4|mov|webm|mkv|m4v)(\\?|$)", RegexOption.IGNORE_CASE).containsMatchIn(it)) },
                        ),
                    )
                }
                threadItems = loadedThreads
                activeThreadIdx = 0
            }
        }
        showDrafts = false
    }

    fun loadScheduledIntoComposer(sp: ScheduledPostItem) {
        activeDraftId = null
        activeDraftReminderIso = null
        editingScheduledId = sp.id
        hadInitialScheduledLinkPreview = sp.linkPreview != null
        linkPreview = sp.linkPreview
        replyPolicyKey = PostDraftItem.normalizeDraftReplyPolicy(sp.replyPolicy)
        scheduledIsoUtc = sp.scheduledFor
        scheduledLabel = formatUtcIsoReadable(sp.scheduledFor)
        maskMode = sp.anonymousMask
        when (sp.kind.lowercase()) {
            "squad" -> {
                mode = "Squad"
                title = sp.title.orEmpty()
                squadBodyField = textFieldValueAtEnd(sp.body)
                if (!sp.communitySlug.isNullOrBlank()) selectedCommunitySlug = sp.communitySlug
                selectedFlairName = sp.flair
                selectedFlairId = sp.flairId
                squadMedia = sp.resolvedMediaItems
            }
            "reel" -> {
                mode = "Reel"
                reelCaption = sp.body
                reelVideoUri = sp.resolvedMediaItems.firstOrNull()?.url?.let { runCatching { Uri.parse(it) }.getOrNull() }
                reelReady = true
            }
            else -> {
                mode = "Post"
                val videoExt = Regex("\\.(mp4|mov|webm|mkv|m4v)(\\?|$)", RegexOption.IGNORE_CASE)
                threadItems = if (sp.threadItems.isNotEmpty()) {
                    sp.threadItems.mapIndexed { idx, it ->
                        ComposeThreadDraft(
                            it.id?.takeIf { id -> id.isNotBlank() } ?: "t-sch-$idx",
                            textFieldValueAtEnd(it.body),
                            it.mediaUrls.map { u -> PostMediaItem(url = u, isVideo = videoExt.containsMatchIn(u)) },
                        )
                    }
                } else {
                    listOf(
                        ComposeThreadDraft(
                            sp.id.ifBlank { "t-sch-0" },
                            textFieldValueAtEnd(sp.body),
                            sp.resolvedMediaItems,
                        ),
                    )
                }
                activeThreadIdx = 0
            }
        }
        showDrafts = false
    }

    fun submitAll() {
        val editingId = editingScheduledId
        val sched = scheduledLabel
        val schedIso = scheduledIsoUtc
        if (editingId != null) {
            val kindStr = when (mode) {
                "Squad" -> "squad"
                "Reel" -> "reel"
                else -> "pulse"
            }
            val sBody = when (mode) {
                "Squad" -> squadBody.trim()
                "Reel" -> reelCaption.trim()
                else -> mainText.trim()
            }
            val sTitle = if (mode == "Squad") title.trim().ifBlank { null } else null
            val sMedia = when (mode) {
                "Squad" -> squadMedia
                "Reel" -> listOfNotNull(reelVideoUri?.toString()?.let { PostMediaItem(url = it, isVideo = true) })
                else -> mainItem.mediaItems
            }
            val sSlug = if (mode == "Squad") selectedCommunitySlug else null
            val sFlair = if (mode == "Squad") (if (maskMode) "Anonymous" else (selectedFlair?.name ?: selectedFlairName)) else null
            val sLp = if (mode != "Reel") linkPreview else null
            val clearLp = mode != "Reel" && sLp == null && hadInitialScheduledLinkPreview
            val nextIso = schedIso ?: futureHoursIsoUtc(1)
            val nextLbl = sched ?: formatUtcIsoReadable(nextIso)
            localScheduledPosts = localScheduledPosts.map {
                if (it.id != editingId) it
                else it.copy(
                    kind = kindStr,
                    title = sTitle,
                    body = sBody,
                    communitySlug = sSlug,
                    flair = sFlair,
                    replyPolicy = PostDraftItem.normalizeDraftReplyPolicy(replyPolicyKey),
                    mediaUrls = sMedia.mapNotNull { m -> m.url },
                    mediaItems = sMedia,
                    linkPreview = sLp,
                    scheduledFor = nextIso,
                )
            }
            val updatedThreads = if (mode == "Post") {
                threadItems
                    .filterIndexed { idx, it -> idx == 0 || it.text.isNotBlank() || it.mediaItems.isNotEmpty() }
                    .map { ComposeThreadEntry(it.text.trim(), it.mediaItems.firstOrNull()?.resId, it.mediaItems) }
            } else null
            onUpdateScheduledPost(
                editingId,
                kindStr,
                sTitle,
                sBody,
                sSlug,
                sFlair,
                PostDraftItem.normalizeDraftReplyPolicy(replyPolicyKey),
                sMedia,
                sLp,
                clearLp,
                nextIso,
                nextLbl,
                updatedThreads,
            )
            onClose()
            return
        }
        if (sched != null && schedIso != null) {
            val kindStr = when (mode) {
                "Squad" -> "squad"
                "Reel" -> "reel"
                else -> "pulse"
            }
            val sBody = when (mode) {
                "Squad" -> squadBody.trim()
                "Reel" -> reelCaption.trim().ifBlank { "Scheduled reel" }
                else -> mainText.trim().ifBlank { "Scheduled post" }
            }
            val sTitle = if (mode == "Squad") title.trim().ifBlank { null } else null
            val sMedia = when (mode) {
                "Squad" -> squadMedia
                "Reel" -> listOfNotNull(reelVideoUri?.toString()?.let { PostMediaItem(url = it, isVideo = true) })
                else -> mainItem.mediaItems
            }
            val extraReplies = if (mode == "Post") {
                threadItems.drop(1)
                    .filter { it.text.isNotBlank() || it.mediaItems.isNotEmpty() }
                    .map { ComposeThreadEntry(it.text.trim(), it.mediaItems.firstOrNull()?.resId, it.mediaItems) }
            } else emptyList()
            localScheduledPosts = listOf(
                ScheduledPostItem(
                    id = "sch-${System.currentTimeMillis()}",
                    kind = kindStr,
                    title = sTitle,
                    body = sBody,
                    communitySlug = if (mode == "Squad") selectedCommunitySlug else null,
                    flair = if (mode == "Squad") selectedFlairName else null,
                    flairId = if (mode == "Squad") selectedFlairId else null,
                    replyPolicy = PostDraftItem.normalizeDraftReplyPolicy(replyPolicyKey),
                    mediaUrls = sMedia.mapNotNull { it.url },
                    mediaItems = sMedia,
                    linkPreview = if (mode != "Reel") linkPreview else null,
                    soundTitle = if (mode == "Reel") REEL_SOUNDS.getOrNull(soundIdx) else null,
                    scheduledFor = schedIso,
                ),
            ) + localScheduledPosts
            onSchedulePost(
                kindStr,
                sTitle,
                sBody,
                if (mode == "Squad") selectedCommunitySlug else null,
                if (mode == "Squad") selectedFlairName else null,
                PostDraftItem.normalizeDraftReplyPolicy(replyPolicyKey),
                sMedia,
                extraReplies,
                schedIso,
                sched,
            )
            activeDraftId?.let { onDeleteDraft(it) }
            onToast("Scheduled for $sched")
            onClose()
            return
        }
        when (mode) {
            "Squad" -> {
                onCreateSquad(
                    title.trim(),
                    squadBody.trim(),
                    maskMode,
                    squadMedia,
                    selectedCommunitySlug.ifBlank { "k/general" },
                    selectedFlair?.name ?: selectedFlairName,
                    selectedFlair?.id ?: selectedFlairId,
                    linkPreview,
                )
                activeDraftId?.let { onDeleteDraft(it) }
                onClose()
            }
            "Reel" -> {
                onCreateReel(
                    reelCaption.trim(),
                    REEL_SOUNDS[soundIdx],
                    reelLivePk,
                    reelVideoUri?.toString(),
                )
                activeDraftId?.let { onDeleteDraft(it) }
                onClose()
            }
            else -> {
                val validPolls = if (addPoll) pollOpts.map { it.trim() }.filter { it.isNotEmpty() } else emptyList()
                val extraReplies = threadItems.drop(1)
                    .filter { it.text.isNotBlank() || it.mediaItems.isNotEmpty() }
                    .map { ComposeThreadEntry(it.text.trim(), it.mediaItems.firstOrNull()?.resId, it.mediaItems) }
                val snap = quotedPost?.let {
                    it.quotedPost?.takeIf { q -> q.isComment && it.id == q.id } ?: QuotedPostSnapshot(
                        id = it.id,
                        authorName = it.authorName,
                        handle = it.handle,
                        campus = it.campus,
                        initials = it.initials,
                        accentHex = it.accentHex,
                        avatarRes = it.avatarRes,
                        avatarUrl = it.avatarUrl,
                        isSquareAvatar = it.isSquareAvatar,
                        verified = it.verified,
                        isGov = it.isGov,
                        affiliatedOrg = it.affiliatedOrg,
                        affiliatedOrgAvatarUrl = it.affiliatedOrgAvatarUrl,
                        timeAgo = it.timeAgo,
                        body = it.body,
                        imageRes = it.imageRes,
                        mediaItems = it.mediaItems,
                        space = it.space,
                        isComment = it.category == "quoted-comment",
                        parentPostId = if (it.category == "quoted-comment") it.timestampFull.takeIf { s -> s.isNotBlank() } else null,
                    )
                }
                onCreatePulse(
                    mainText.trim().ifBlank { if (quotedPost != null) "" else "Shared media." },
                    mainItem.mediaItems.firstOrNull()?.resId,
                    validPolls,
                    extraReplies,
                    snap,
                    mainItem.mediaItems,
                    if (quotedPost == null) linkPreview else null,
                )
                activeDraftId?.let { onDeleteDraft(it) }
                onClose()
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
        if (mode == "Reel") {
            ComposeReelModeContent(
                reelVideoUri = reelVideoUri,
                reelMute = reelMute,
                reelSpeed = reelSpeed,
                reelSeekMs = reelSeekMs,
                reelSeekNonce = reelSeekNonce,
                reelDurMs = reelDurMs,
                reelTrimStart = reelTrimStart,
                reelTrimEnd = reelTrimEnd,
                reelFilter = reelFilter,
                frontCamera = frontCamera,
                reelCamController = reelCamController,
                reelRecording = reelRecording,
                reelRecSecs = reelRecSecs,
                soundIdx = soundIdx,
                reelReady = reelReady,
                reelShowEditor = reelShowEditor,
                reelCaption = reelCaption,
                reelExporting = reelExporting,
                reelLivePk = reelLivePk,
                isEditingScheduled = editingScheduledId != null,
                scheduledLabel = scheduledLabel,
                onOpenSchedule = { showScheduleSheet = true },
                richTrans = richTrans,
                onUpdateDuration = { durMs -> if (durMs > 0L && reelDurMs != durMs) reelDurMs = durMs },
                onSeekTo = { ms -> reelSeekMs = ms; reelSeekNonce += 1 },
                onPickVideo = {
                    videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                },
                onClose = requestClose,
                onCycleSound = { soundIdx = (soundIdx + 1) % REEL_SOUNDS.size },
                onFlipCamera = {
                    frontCamera = !frontCamera
                    onToast(if (frontCamera) "Switched to front camera" else "Switched to rear camera")
                },
                onSelectFilter = { reelFilter = it },
                onToggleMute = { reelMute = !reelMute },
                onSelectSpeed = { reelSpeed = it },
                onTrimChange = { s, e -> reelTrimStart = s; reelTrimEnd = e },
                onCaptionChange = { reelCaption = it },
                onRetake = {
                    reelReady = false
                    reelVideoUri = null
                    reelShowEditor = false
                    reelFilter = "Original"
                    reelMute = false
                    reelSpeed = 1f
                    reelTrimStart = 0f
                    reelTrimEnd = 1f
                },
                onToggleEditor = { reelShowEditor = !reelShowEditor },
                onPublishReel = {
                    val raw = reelVideoUri
                    if (raw != null && (reelMute || reelTrimStart > 0.01f || reelTrimEnd < 0.99f)) {
                        scope.launch {
                            reelExporting = true
                            val trimmed = trimMp4Video(
                                ctx,
                                raw,
                                (reelDurMs * reelTrimStart).toLong(),
                                (reelDurMs * reelTrimEnd).toLong(),
                                reelMute,
                            ) ?: raw
                            reelVideoUri = trimmed
                            reelExporting = false
                            submitAll()
                        }
                    } else {
                        submitAll()
                    }
                },
                onSelectLivePk = { reelLivePk = it },
                onToggleRecord = {
                    if (reelRecording) {
                        reelRecording = false
                        reelCamController.stopVideoRecording { file ->
                            if (file != null) {
                                reelVideoUri = Uri.fromFile(file)
                                reelReady = true
                            } else {
                                onToast("Hold a bit longer to record your Reel")
                            }
                        }
                    } else {
                        val hasMic = androidx.core.content.ContextCompat.checkSelfPermission(
                            ctx,
                            android.Manifest.permission.RECORD_AUDIO,
                        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                        if (!hasMic) {
                            reelMicLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                        } else {
                            reelCamController.startVideoRecording(
                                ctx,
                                onStarted = { reelRecording = true },
                                onError = { onToast(it) },
                            )
                        }
                    }
                },
                onSwitchMode = { mode = it },
                onSaveDraft = { saveCurrentModeAsDraft() },
            )
        } else {
            Box(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
            KruzCenteredFeedContainer(modifier = Modifier.fillMaxSize(), maxWidth = 680.dp) {
            Column(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
                // Clean X-style header: Cancel left · Drafts + Post/Schedule right
                Column(modifier = Modifier.fillMaxWidth().background(p.bgCanvas).statusBarsPadding()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Cancel",
                            color = p.inkSecondary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.clickable(onClick = requestClose),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            val hasContentToSave = when (mode) {
                                "Squad" -> title.isNotBlank() || squadBody.isNotBlank() || squadMedia.isNotEmpty()
                                "Reel" -> reelCaption.isNotBlank() || reelVideoUri != null
                                else -> threadItems.any { it.text.isNotBlank() || it.mediaItems.isNotEmpty() }
                            }
                            if (hasContentToSave) {
                                Text(
                                    if (activeDraftId != null) "Update" else "Save",
                                    color = p.brand,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable { saveCurrentModeAsDraft() },
                                )
                            }
                            val count = localDrafts.size + localScheduledPosts.size
                            Text(
                                if (count > 0) "Drafts ($count)" else "Drafts",
                                color = p.inkSecondary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clickable {
                                    draftsTab = if (localScheduledPosts.isNotEmpty() && localDrafts.isEmpty()) 1 else 0
                                    showDrafts = true
                                },
                            )
                            Text(
                                when {
                                    editingScheduledId != null -> "Save"
                                    quotedPost != null -> "Quote"
                                    scheduledLabel != null -> "Schedule"
                                    else -> "Post"
                                },
                                color = if (canSubmit) p.btnSolidInk else p.inkMuted,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (canSubmit) p.btnSolidBg else p.bgCard)
                                    .clickable(enabled = canSubmit) { submitAll() }
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                            )
                        }
                    }

                    // Flat underline mode tabs (hidden when quoting)
                    if (quotedPost == null) {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            listOf("Post", "Reel", "Squad").forEach { m ->
                                val active = mode == m
                                Box(
                                    modifier = Modifier.weight(1f).height(40.dp).clickable { mode = m },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(m, color = if (active) p.inkPrimary else p.inkMuted, fontSize = 13.5.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                                    if (active) {
                                        Box(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(0.45f).height(2.dp).clip(CircleShape).background(p.inkPrimary))
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 24.dp),
                ) {
                    if (mode == "Post") {
                        // X-style Scheduled banner right above text
                        scheduledLabel?.let { sched ->
                            Row(
                                modifier = Modifier
                                    .padding(start = 52.dp, bottom = 10.dp)
                                    .clickable { showScheduleSheet = true },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(KruzIcons.CalendarBlank, contentDescription = null, tint = p.brand, modifier = Modifier.size(14.dp))
                                Text("Will send $sched", color = p.inkSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Edit",
                                    color = p.brand,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(start = 4.dp),
                                )
                            }
                        }

                        threadItems.forEachIndexed { idx, item ->
                            val isActive = idx == safeActiveIdx
                            val dimAlpha = if (threadItems.size > 1 && !isActive) 0.58f else 1f
                            val avatarSize = if (idx == 0) 40.dp else 34.dp
                            val railColor = p.borderStrong
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .drawBehind {
                                        val railX = 20.dp.toPx()
                                        val startY = (avatarSize + 6.dp).toPx()
                                        val endY = size.height - 4.dp.toPx()
                                        if (endY > startY) {
                                            drawLine(
                                                color = railColor,
                                                start = Offset(railX, startY),
                                                end = Offset(railX, endY),
                                                strokeWidth = 2.dp.toPx(),
                                                cap = StrokeCap.Round,
                                            )
                                        }
                                    }
                                    .alpha(dimAlpha)
                                    .clickable { activeThreadIdx = idx },
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier.width(40.dp),
                                    contentAlignment = Alignment.TopCenter,
                                ) {
                                    KruzAvatar(selfInitials, 0xFF2E323B, userAvatarRes, isSelfAvatar = true, size = avatarSize)
                                }

                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(
                                            bottom = if (idx < threadItems.lastIndex) 16.dp
                                            else if (quotedPost != null) 6.dp
                                            else 12.dp,
                                        ),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                            Text(userHandle.ifBlank { "you" }, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                                            if (threadItems.size > 1) {
                                                Text(
                                                    "${idx + 1}/${threadItems.size}",
                                                    color = p.inkMuted,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .background(p.bgCard)
                                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                        if (idx > 0) {
                                            Icon(
                                                KruzIcons.XBold,
                                                contentDescription = "Remove post",
                                                tint = p.inkMuted,
                                                modifier = Modifier.size(14.dp).clickable {
                                                    val next = threadItems.filterIndexed { i, _ -> i != idx }
                                                    threadItems = next
                                                    activeThreadIdx = safeActiveIdx.coerceAtMost(next.lastIndex)
                                                },
                                            )
                                        }
                                    }

                                    val hasBelow = item.mediaItems.isNotEmpty() || (idx == 0 && (quotedPost != null || addPoll))
                                    com.kruz.app.ui.components.KruzRichTextField(
                                        value = item.field,
                                        onValueChange = { next ->
                                            activeThreadIdx = idx
                                            threadItems = threadItems.mapIndexed { i, old -> if (i == idx) old.copy(field = next) else old }
                                        },
                                        placeholder = if (idx == 0) {
                                            if (quotedPost != null) "Add a comment..."
                                            else if (addPoll) "Ask a question..."
                                            else "What's happening?"
                                        } else "Add to this thread...",
                                        textStyle = TextStyle(color = p.inkPrimary, fontSize = 16.sp, lineHeight = 22.sp),
                                        placeholderColor = p.inkMuted,
                                        maxLines = 14,
                                        onFocusChanged = { focused -> if (focused) activeThreadIdx = idx },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = if (hasBelow) 24.dp else if (idx == 0) 44.dp else 28.dp),
                                    )

                                    // Per-thread-item multi-photo (1-4) or video preview hugs right beneath text (ZERO dead gap!)
                                    if (item.mediaItems.isNotEmpty()) {
                                        KruzMediaGrid(
                                            media = item.mediaItems,
                                            maxHeightDp = 188.dp,
                                            modifier = Modifier.padding(top = 2.dp),
                                            onRemoveAt = { removeIdx ->
                                                threadItems = threadItems.mapIndexed { i, old ->
                                                    if (i == idx) old.copy(mediaItems = old.mediaItems.filterIndexed { mi, _ -> mi != removeIdx }) else old
                                                }
                                            },
                                        )
                                    }

                                    // Item-0-only attachments (Link Preview, Quote, Poll, Location) stay anchored to post #1
                                    if (idx == 0) {
                                        if (quotedPost == null) {
                                            if (fetchingLinkPreview && linkPreview == null) {
                                                Text(
                                                    "Loading link preview…",
                                                    color = p.inkMuted,
                                                    fontSize = 12.sp,
                                                    modifier = Modifier.padding(vertical = 4.dp),
                                                )
                                            }
                                            val curLp = linkPreview
                                            if (curLp != null) {
                                                KruzLinkPreviewCard(
                                                    preview = curLp,
                                                    compact = true,
                                                    modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
                                                    onRemove = {
                                                        val typed = kruzExtractFirstUrl(item.text)
                                                        dismissedPreviewUrls = dismissedPreviewUrls + listOfNotNull(curLp.url, typed)
                                                        linkPreview = null
                                                    },
                                                )
                                            }
                                        }
                                        if (quotedPost != null) {
                                            ComposeQuotedPostPreview(quotedPost = quotedPost)
                                        }

                                        if (addPoll) {
                                            ComposePollEditorCard(
                                                pollOpts = pollOpts,
                                                onPollOptsChange = { pollOpts = it },
                                                pollDays = pollDays,
                                                onPollDaysChange = { pollDays = it },
                                                pollHours = pollHours,
                                                onPollHoursChange = { pollHours = it },
                                                pollMinutes = pollMinutes,
                                                onPollMinutesChange = { pollMinutes = it },
                                                onRemovePoll = { addPoll = false },
                                            )
                                        }

                                        if (locationTag != null) {
                                            Row(
                                                modifier = Modifier.padding(top = 2.dp, bottom = 2.dp),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                Text(
                                                    "$locationTag ×",
                                                    color = p.inkPrimary,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.clip(CircleShape).background(p.bgCard).clickable { locationTag = null }.padding(horizontal = 10.dp, vertical = 5.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Connected Add to thread row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    threadItems = threadItems + ComposeThreadDraft("t-${System.currentTimeMillis()}")
                                    activeThreadIdx = threadItems.lastIndex
                                }
                                .padding(top = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(modifier = Modifier.width(40.dp), contentAlignment = Alignment.Center) {
                                KruzAvatar(selfInitials, 0xFF2E323B, userAvatarRes, isSelfAvatar = true, size = 24.dp, modifier = Modifier.alpha(0.45f))
                            }
                            Text("Add to thread", color = p.inkMuted, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        }
                    } else {
                        scheduledLabel?.let { sched ->
                            Row(
                                modifier = Modifier
                                    .padding(bottom = 10.dp)
                                    .clickable { showScheduleSheet = true },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(KruzIcons.CalendarBlank, contentDescription = null, tint = p.brand, modifier = Modifier.size(14.dp))
                                Text("Will send $sched", color = p.inkSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Edit",
                                    color = p.brand,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(start = 4.dp),
                                )
                            }
                        }
                        ComposeSquadBody(
                            communities = communities,
                            selectedCommunitySlug = selectedCommunitySlug,
                            onSelectCommunity = { slug ->
                                selectedCommunitySlug = slug
                            },
                            title = title,
                            onTitleChange = { title = it },
                            selectedFlair = selectedFlair,
                            commRequireFlair = commRequireFlair,
                            commIsAdmin = commIsAdmin,
                            maskMode = maskMode,
                            onMaskModeChange = { maskMode = it },
                            squadBodyField = squadBodyField,
                            squadBody = squadBody,
                            onSquadBodyFieldChange = { squadBodyField = it },
                            squadMedia = squadMedia,
                            onRemoveSquadMediaAt = { ri -> squadMedia = squadMedia.filterIndexed { i, _ -> i != ri } },
                            richTrans = richTrans,
                            onOpenFlairPicker = { showFlairPicker = true },
                            onOpenManageFlairs = { showManageFlairsInCompose = true },
                        )
                        if (fetchingLinkPreview && linkPreview == null) {
                            Text(
                                "Loading link preview…",
                                color = p.inkMuted,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }
                        val curSquadLp = linkPreview
                        if (curSquadLp != null) {
                            KruzLinkPreviewCard(
                                preview = curSquadLp,
                                compact = true,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                                onRemove = {
                                    val typed = kruzExtractFirstUrl(squadBody)
                                    dismissedPreviewUrls = dismissedPreviewUrls + listOfNotNull(curSquadLp.url, typed)
                                    linkPreview = null
                                },
                            )
                        }
                    }
                }

                // Live @mention autocomplete right above toolbar
                if (mentionQuery != null) {
                    KruzMentionSuggestions(
                        query = mentionQuery,
                        onSelect = { handle ->
                            if (mode == "Post") {
                                threadItems = threadItems.mapIndexed { i, old ->
                                    if (i == safeActiveIdx) old.copy(field = old.field.withInsertedMention(handle)) else old
                                }
                            } else {
                                squadBodyField = squadBodyField.withInsertedMention(handle)
                            }
                        },
                    )
                }
                val composeActiveText = if (mode == "Post") activeItem.text else squadBody
                val composeEmojiQuery = com.kruz.app.ui.components.activeEmojiShortcodeQuery(composeActiveText)
                if (composeEmojiQuery != null && (mode == "Post" || mode == "Squad")) {
                    com.kruz.app.ui.components.KruzEmojiShortcodeSuggestions(
                        query = composeEmojiQuery,
                        onSelect = { em ->
                            val nextText = com.kruz.app.ui.components.insertCustomEmojiTokenAtTail(composeActiveText, em)
                            if (mode == "Post") {
                                threadItems = threadItems.mapIndexed { i, old ->
                                    if (i == safeActiveIdx) old.copy(field = textFieldValueAtEnd(nextText)) else old
                                }
                            } else {
                                squadBodyField = textFieldValueAtEnd(nextText)
                            }
                        },
                    )
                }

                if (showGallery && (mode == "Post" || mode == "Squad")) {
                    val curMedia = if (mode == "Post") activeItem.mediaItems else squadMedia
                    ComposeGalleryPickerBar(
                        galleryTab = galleryTab,
                        onSelectTab = { galleryTab = it },
                        curMedia = curMedia,
                        onSetMedia = { next ->
                            if (mode == "Post") {
                                threadItems = threadItems.mapIndexed { i, old -> if (i == safeActiveIdx) old.copy(mediaItems = next) else old }
                                if (next.isNotEmpty() && safeActiveIdx == 0) addPoll = false
                            } else {
                                squadMedia = next
                            }
                        },
                        hasPhotoPerm = hasPhotoPerm,
                        hasVideoPerm = hasVideoPerm,
                        recentPhotos = recentPhotos,
                        recentVideos = recentVideos,
                        onPickFromGallery = { photoMultiPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        onPickVideo = { videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                        onRequestMediaPerms = { mediaPermLauncher.launch(KruzDeviceGallery.requiredMediaPermissions()) },
                        onToast = onToast,
                        onDone = { showGallery = false },
                    )
                }

                // SINGLE clean borderless X-style "Who can reply?" control (zero duplicate pill next to handle!)
                if (mode == "Post") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(p.bgCanvas)
                            .clickable { showReplyPolicySheet = true }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Icon(activePolicy.icon, contentDescription = null, tint = p.brand, modifier = Modifier.size(16.dp))
                        Text(
                            activePolicy.controlLabel,
                            color = p.brand,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                Row(
                    modifier = Modifier.fillMaxWidth().background(p.bgCanvas).kruzImeNavPadding().padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (showGallery && galleryTab == "photos") KruzIcons.ImageFill else KruzIcons.Image,
                            contentDescription = "Photos",
                            tint = if (showGallery && galleryTab == "photos") p.brand else if (mode == "Post" && addPoll && safeActiveIdx == 0) p.inkMuted else p.inkSecondary,
                            modifier = Modifier.size(21.dp).clickable {
                                if (mode == "Post" && addPoll && safeActiveIdx == 0) {
                                    onToast("Remove the poll to attach photos")
                                } else {
                                    galleryTab = "photos"
                                    showGallery = true
                                }
                            },
                        )
                        Icon(
                            KruzIcons.CameraBold,
                            contentDescription = "Take photo with AR camera",
                            tint = p.inkSecondary,
                            modifier = Modifier.size(21.dp).clickable {
                                if (mode == "Post" && addPoll && safeActiveIdx == 0) {
                                    onToast("Remove the poll to attach photos")
                                } else {
                                    showArCamera = true
                                }
                            },
                        )
                        Icon(
                            if (showGallery && galleryTab == "videos") KruzIcons.VideoCameraFill else KruzIcons.VideoCamera,
                            contentDescription = "Video",
                            tint = if (showGallery && galleryTab == "videos") p.brand else if (mode == "Post" && addPoll && safeActiveIdx == 0) p.inkMuted else p.inkSecondary,
                            modifier = Modifier.size(21.dp).clickable {
                                if (mode == "Post" && addPoll && safeActiveIdx == 0) {
                                    onToast("Remove the poll to attach a video")
                                } else {
                                    galleryTab = "videos"
                                    showGallery = true
                                }
                            },
                        )
                        if (mode == "Post" || mode == "Squad") {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .border(1.2.dp, if (mode == "Post" && addPoll && safeActiveIdx == 0) p.inkMuted else p.inkSecondary, RoundedCornerShape(5.dp))
                                    .clickable {
                                        if (mode == "Post" && addPoll && safeActiveIdx == 0) {
                                            onToast("Remove the poll to attach a GIF")
                                        } else {
                                            gifEmojiTab = "gif"
                                        }
                                    }
                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                            ) {
                                Text(
                                    "GIF",
                                    color = if (mode == "Post" && addPoll && safeActiveIdx == 0) p.inkMuted else p.inkSecondary,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                            }
                            Icon(
                                KruzIcons.Smiley,
                                contentDescription = "Emoji",
                                tint = p.inkSecondary,
                                modifier = Modifier.size(20.dp).clickable { gifEmojiTab = "custom" },
                            )
                        }
                        if (mode == "Squad") {
                            Icon(
                                KruzIcons.CalendarBlank,
                                contentDescription = "Schedule Squad post",
                                tint = if (scheduledLabel != null) p.brand else p.inkSecondary,
                                modifier = Modifier.size(20.dp).clickable {
                                    reschedulingTargetId = null
                                    showScheduleSheet = true
                                },
                            )
                        }
                        if (mode == "Post") {
                            Icon(
                                KruzIcons.ChartBar,
                                contentDescription = "Poll",
                                tint = if (addPoll) p.brand else p.inkSecondary,
                                modifier = Modifier.size(21.dp).clickable {
                                    if (threadItems[0].mediaItems.isNotEmpty() && !addPoll) {
                                        threadItems = threadItems.mapIndexed { i, old -> if (i == 0) old.copy(mediaItems = emptyList()) else old }
                                        showGallery = false
                                    }
                                    activeThreadIdx = 0
                                    addPoll = !addPoll
                                },
                            )
                            Icon(
                                KruzIcons.MapPin,
                                contentDescription = "Location",
                                tint = if (locationTag != null) p.brand else p.inkSecondary,
                                modifier = Modifier.size(20.dp).clickable { locationTag = if (locationTag != null) null else "Akoka, $campus" },
                            )
                            Icon(
                                KruzIcons.CalendarBlank,
                                contentDescription = "Schedule",
                                tint = if (scheduledLabel != null) p.brand else p.inkSecondary,
                                modifier = Modifier.size(20.dp).clickable {
                                    if (addPoll) {
                                        onToast("Polls publish immediately — remove poll to schedule")
                                    } else {
                                        reschedulingTargetId = null
                                        showScheduleSheet = true
                                    }
                                },
                            )
                            Icon(
                                KruzIcons.At,
                                contentDescription = "Mention",
                                tint = p.inkSecondary,
                                modifier = Modifier.size(20.dp).clickable {
                                    threadItems = threadItems.mapIndexed { i, old ->
                                        if (i == safeActiveIdx) {
                                            old.copy(field = old.field.insertAtCursor("@", autoLeadingSpace = true))
                                        } else old
                                    }
                                },
                            )
                            Icon(
                                KruzIcons.Hash,
                                contentDescription = "Tag",
                                tint = p.inkSecondary,
                                modifier = Modifier.size(20.dp).clickable {
                                    threadItems = threadItems.mapIndexed { i, old ->
                                        if (i == safeActiveIdx) {
                                            old.copy(field = old.field.insertAtCursor("#$campus ", autoLeadingSpace = true))
                                        } else old
                                    }
                                },
                            )
                            if (onOpenCreateSpace != null) {
                                Icon(
                                    KruzIcons.Broadcast,
                                    contentDescription = "Start or schedule Space",
                                    tint = p.brand,
                                    modifier = Modifier.size(20.dp).clickable {
                                        onClose()
                                        onOpenCreateSpace()
                                    },
                                )
                            }
                        }
                    }
                    if (mode == "Post") {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (charCount > 240) {
                                Text("${280 - charCount}", color = ringColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            val ringTrack = p.borderStrong
                            Canvas(modifier = Modifier.size(22.dp)) {
                                drawCircle(color = ringTrack, style = Stroke(width = 2.2.dp.toPx()))
                                if (charRatio > 0f) {
                                    drawArc(
                                        color = ringColor,
                                        startAngle = -90f,
                                        sweepAngle = 360f * charRatio,
                                        useCenter = false,
                                        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }
            }
        }

        // X-style "Who can reply?" Draggable Bottom Sheet
        if (showReplyPolicySheet) {
            ComposeReplyPolicySheet(
                replyPolicyKey = replyPolicyKey,
                onSelectPolicy = {
                    replyPolicyKey = it
                    showReplyPolicySheet = false
                },
                onDismiss = { showReplyPolicySheet = false },
            )
        }

        ComposeSquadFlairDialogs(
            showFlairPicker = showFlairPicker,
            showManageFlairs = showManageFlairsInCompose,
            selectedCommunitySlug = selectedCommunitySlug,
            communityFlairs = communityFlairs,
            selectedFlairId = selectedFlair?.id ?: selectedFlairId,
            commRequireFlair = commRequireFlair,
            maskMode = maskMode,
            commIsAdmin = commIsAdmin,
            onSelectFlair = { picked ->
                selectedFlair = picked
                selectedFlairId = picked?.id
                selectedFlairName = picked?.name
            },
            onOpenManage = { showManageFlairsInCompose = true },
            onDismissPicker = { showFlairPicker = false },
            onFlairsUpdated = { nextFlairs, nextReq ->
                communityFlairs = nextFlairs
                commRequireFlair = nextReq
                val updatedSel = selectedFlair?.id?.let { id -> nextFlairs.firstOrNull { it.id == id } }
                selectedFlair = updatedSel
                selectedFlairId = updatedSel?.id
                selectedFlairName = updatedSel?.name
            },
            onToast = onToast,
            onDismissManage = { showManageFlairsInCompose = false },
        )

        if (showArCamera) {
            com.kruz.app.ui.components.KruzArCameraSheet(
                onPhotoCaptured = { uri, filterId ->
                    showArCamera = false
                    val newItem = PostMediaItem(url = uri.toString(), isVideo = false)
                    if (mode == "Post") {
                        val existing = threadItems[safeActiveIdx].mediaItems
                        if (existing.size < 4) {
                            threadItems = threadItems.mapIndexed { i, old ->
                                if (i == safeActiveIdx) old.copy(mediaItems = existing + newItem) else old
                            }
                            if (safeActiveIdx == 0) addPoll = false
                        }
                    } else if (mode == "Squad") {
                        if (squadMedia.size < 4) {
                            squadMedia = squadMedia + newItem
                        }
                    }
                    onToast(if (filterId != "none") "Captured with lens" else "Photo captured")
                },
                onClose = { showArCamera = false },
            )
        }

        // X-style "Schedule post" Draggable Bottom Sheet
        if (showScheduleSheet) {
            ComposeScheduleSheet(
                isRescheduling = reschedulingTargetId != null,
                hasExistingSchedule = scheduledLabel != null,
                schedDayIdx = schedDayIdx,
                schedHour = schedHour,
                schedMinIdx = schedMinIdx,
                schedAmPm = schedAmPm,
                onChangeDay = { schedDayIdx = it },
                onChangeHour = { schedHour = it },
                onChangeMin = { schedMinIdx = it },
                onToggleAmPm = { schedAmPm = if (schedAmPm == "AM") "PM" else "AM" },
                onClear = {
                    scheduledLabel = null
                    scheduledIsoUtc = null
                    showScheduleSheet = false
                },
                onConfirm = { preview, computedIso ->
                    val targetId = reschedulingTargetId
                    if (targetId != null) {
                        localScheduledPosts = localScheduledPosts.map {
                            if (it.id == targetId) it.copy(scheduledFor = computedIso) else it
                        }
                        onReschedulePost(targetId, computedIso, preview)
                        reschedulingTargetId = null
                        showScheduleSheet = false
                        onToast("Rescheduled for $preview")
                    } else {
                        scheduledLabel = preview
                        scheduledIsoUtc = computedIso
                        showScheduleSheet = false
                        onToast("Post scheduled for $preview")
                    }
                },
                onDismiss = {
                    reschedulingTargetId = null
                    showScheduleSheet = false
                },
            )
        }

        // Two-tab Drafts & Scheduled Posts Manager Sheet
        if (showDrafts) {
            ComposeDraftsManagerSheet(
                drafts = localDrafts,
                scheduledPosts = localScheduledPosts,
                draftsTab = draftsTab,
                communities = communities,
                authorName = draftConfig.userName.ifBlank { userHandle.ifBlank { "You" } },
                authorHandle = userHandle,
                authorAvatarUrl = draftConfig.userAvatarUrl,
                authorIsSquare = draftConfig.userIsSquare,
                authorVerified = draftConfig.userVerified,
                authorIsOrg = draftConfig.userIsOrg,
                authorIsGov = draftConfig.userIsGov,
                authorAffiliatedOrg = draftConfig.userAffiliatedOrg,
                authorAffiliatedOrgAvatarUrl = draftConfig.userAffiliatedOrgAvatarUrl,
                onSelectTab = { draftsTab = it },
                onLoadDraft = ::loadDraftIntoComposer,
                onEditScheduled = ::loadScheduledIntoComposer,
                onToggleDraftReminder = { d ->
                    val hasReminder = d.reminderEnabled && !d.reminderAt.isNullOrBlank()
                    val nextIso = if (hasReminder) null else futureHoursIsoUtc(2)
                    localDrafts = localDrafts.map {
                        if (it.id == d.id) it.copy(reminderAt = nextIso, reminderEnabled = nextIso != null) else it
                    }
                    onToggleDraftReminder(d, nextIso)
                },
                onDeleteDraft = { d ->
                    localDrafts = localDrafts.filterNot { it.id == d.id }
                    if (activeDraftId == d.id) activeDraftId = null
                    onDeleteDraft(d.id)
                },
                onRescheduleScheduled = { sp ->
                    reschedulingTargetId = sp.id
                    showDrafts = false
                    showScheduleSheet = true
                },
                onPublishScheduledNow = { sp ->
                    localScheduledPosts = localScheduledPosts.filterNot { it.id == sp.id }
                    onPublishScheduledNow(sp.id)
                    onToast("Published scheduled post")
                },
                onDeleteScheduled = { sp ->
                    localScheduledPosts = localScheduledPosts.filterNot { it.id == sp.id }
                    onDeleteScheduledPost(sp.id)
                },
                onDismiss = { showDrafts = false },
            )
        }
        if (showUnsavedDialog) {
            val hasContentToSave = when (mode) {
                "Squad" -> title.isNotBlank() || squadBody.isNotBlank() || squadMedia.isNotEmpty()
                "Reel" -> reelCaption.isNotBlank() || reelVideoUri != null
                else -> threadItems.any { it.text.isNotBlank() || it.mediaItems.isNotEmpty() }
            }
            ComposeUnsavedChangesDialog(
                isEditingScheduled = editingScheduledId != null,
                isEditingDraft = activeDraftId != null,
                hasContentToSave = hasContentToSave,
                canSubmit = canSubmit,
                onSaveChanges = {
                    showUnsavedDialog = false
                    submitAll()
                },
                onSaveDraft = {
                    showUnsavedDialog = false
                    saveCurrentModeAsDraft()
                    onClose()
                },
                onDiscard = {
                    showUnsavedDialog = false
                    onClose()
                },
                onDismiss = { showUnsavedDialog = false },
            )
        }
        gifEmojiTab?.let { startTab ->
            com.kruz.app.ui.components.KruzGifEmojiSheet(
                initialTab = startTab,
                allowGif = mode == "Post" || mode == "Squad",
                onSelectGif = { gif ->
                    val newMedia = PostMediaItem(url = gif.url, isVideo = false)
                    if (mode == "Post") {
                        val existing = threadItems[safeActiveIdx].mediaItems.filterNot { it.isVideo }
                        val merged = (existing + newMedia).take(4)
                        threadItems = threadItems.mapIndexed { i, old -> if (i == safeActiveIdx) old.copy(mediaItems = merged) else old }
                        if (safeActiveIdx == 0) addPoll = false
                    } else if (mode == "Squad") {
                        squadMedia = (squadMedia.filterNot { it.isVideo } + newMedia).take(4)
                    }
                    gifEmojiTab = null
                },
                onSelectEmoji = { token ->
                    if (mode == "Post") {
                        threadItems = threadItems.mapIndexed { i, old ->
                            if (i == safeActiveIdx) old.copy(field = old.field.insertAtCursor(token, autoLeadingSpace = false)) else old
                        }
                    } else if (mode == "Squad") {
                        squadBodyField = squadBodyField.insertAtCursor(token, autoLeadingSpace = false)
                    }
                    gifEmojiTab = null
                },
                onDismiss = { gifEmojiTab = null },
            )
        }
    }
}

@Composable
private fun ComposeQuotedPostPreview(quotedPost: PulsePostItem) {
    val p = LocalKruzPalette.current
    Column(
        modifier = Modifier
            .padding(top = 4.dp, bottom = 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(p.bgSubtle)
            .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            KruzAvatar(
                initials = quotedPost.initials,
                colorHex = quotedPost.accentHex,
                drawableRes = quotedPost.avatarRes,
                avatarUrl = quotedPost.avatarUrl,
                size = 18.dp,
                isSquare = quotedPost.isSquareAvatar,
            )
            Text(quotedPost.authorName, color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            if (quotedPost.verified) VerifiedBadge(size = 12.dp, isOrg = quotedPost.isSquareAvatar, isGov = quotedPost.isGov)
            if (!quotedPost.affiliatedOrg.isNullOrBlank()) {
                KruzAffiliateBadge(orgName = quotedPost.affiliatedOrg, avatarUrl = quotedPost.affiliatedOrgAvatarUrl, size = 12.dp)
            }
            if (quotedPost.category == "quoted-comment") {
                Text(
                    "Comment",
                    color = p.brand,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(p.brand.copy(alpha = 0.14f))
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
            Text(
                "@${quotedPost.handle}${if (quotedPost.timeAgo.isNotBlank() && quotedPost.category != "quoted-comment") " · ${quotedPost.timeAgo}" else ""}",
                color = p.inkMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (quotedPost.body.isNotBlank()) {
            Text(quotedPost.body, color = p.inkSecondary, fontSize = 13.5.sp, lineHeight = 19.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (quotedPost.space != null) {
            com.kruz.app.ui.components.KruzEmbeddedSpaceCard(space = quotedPost.space)
        }
        val previewMedia = quotedPost.effectiveMedia
        if (previewMedia.isNotEmpty()) {
            KruzMediaGrid(media = previewMedia, maxHeightDp = 150.dp, flush = true)
        }
    }
}

@Composable
private fun ComposePollEditorCard(
    pollOpts: List<String>,
    onPollOptsChange: (List<String>) -> Unit,
    pollDays: Int,
    onPollDaysChange: (Int) -> Unit,
    pollHours: Int,
    onPollHoursChange: (Int) -> Unit,
    pollMinutes: Int,
    onPollMinutesChange: (Int) -> Unit,
    onRemovePoll: () -> Unit,
) {
    val p = LocalKruzPalette.current
    Column(
        modifier = Modifier
            .padding(top = 4.dp, bottom = 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(p.bgSubtle)
            .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        pollOpts.forEachIndexed { i, opt ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(p.bgCanvas)
                        .border(1.dp, p.borderHairline, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    BasicTextField(
                        value = opt,
                        onValueChange = { next ->
                            if (next.length <= 25) {
                                onPollOptsChange(pollOpts.mapIndexed { pIdx, old -> if (pIdx == i) next else old })
                            }
                        },
                        textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp),
                        cursorBrush = SolidColor(p.brand),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            if (opt.isEmpty()) Text("Choice ${i + 1}${if (i >= 2) " (optional)" else ""}", color = p.inkMuted, fontSize = 14.sp)
                            inner()
                        },
                    )
                    Text("${opt.length}/25", color = p.inkMuted, fontSize = 11.sp)
                }
                if (i >= 2) {
                    Icon(
                        KruzIcons.XBold,
                        contentDescription = "Remove choice",
                        tint = p.inkMuted,
                        modifier = Modifier.size(16.dp).clickable {
                            onPollOptsChange(pollOpts.filterIndexed { pIdx, _ -> pIdx != i })
                        },
                    )
                }
            }
        }

        if (pollOpts.size < 4) {
            Text(
                "+ Add choice",
                color = p.brand,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { onPollOptsChange(pollOpts + "") },
            )
        }

        HorizontalDivider(color = p.borderHairline)

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Poll length", color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text(formatPollDuration(pollDays, pollHours, pollMinutes), color = p.brand, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PollDurationStepper("Days", pollDays, 0, 7, Modifier.weight(1f), onPollDaysChange)
                PollDurationStepper("Hours", pollHours, 0, 23, Modifier.weight(1f), onPollHoursChange)
                PollDurationStepper("Min", pollMinutes, if (pollDays == 0 && pollHours == 0) 5 else 0, 59, Modifier.weight(1f), onPollMinutesChange)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onRemovePoll)
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("Remove poll", color = p.crimson, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ComposeGalleryPickerBar(
    galleryTab: String,
    onSelectTab: (String) -> Unit,
    curMedia: List<PostMediaItem>,
    onSetMedia: (List<PostMediaItem>) -> Unit,
    hasPhotoPerm: Boolean,
    hasVideoPerm: Boolean,
    recentPhotos: List<DeviceMediaEntry>,
    recentVideos: List<DeviceMediaEntry>,
    onPickFromGallery: () -> Unit,
    onPickVideo: () -> Unit,
    onRequestMediaPerms: () -> Unit,
    onToast: (String) -> Unit,
    onDone: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val photoCount = curMedia.count { !it.isVideo }
    HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(p.bgCanvas)
            .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("photos" to "Photos ($photoCount/4)", "videos" to "Videos").forEach { (key, label) ->
                    val active = galleryTab == key
                    Text(
                        label,
                        color = if (active) p.btnSolidInk else p.inkSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (active) p.btnSolidBg else p.bgCard)
                            .clickable { onSelectTab(key) }
                            .padding(horizontal = 11.dp, vertical = 5.dp),
                    )
                }
            }
            Text(
                "Done",
                color = p.brand,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable(onClick = onDone),
            )
        }

        if (galleryTab == "photos") {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                item(key = "pick_photo_btn") {
                    Column(
                        modifier = Modifier
                            .size(82.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(p.bgCard)
                            .border(1.dp, p.borderHairline, RoundedCornerShape(10.dp))
                            .clickable(onClick = onPickFromGallery),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(KruzIcons.PlusBold, contentDescription = "Pick from gallery", tint = p.inkPrimary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.height(3.dp))
                        Text("Gallery", color = p.inkSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (!hasPhotoPerm) {
                    item(key = "perm_photos") {
                        Row(
                            modifier = Modifier
                                .height(82.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(p.bgSubtle)
                                .border(1.dp, p.borderHairline, RoundedCornerShape(10.dp))
                                .clickable(onClick = onRequestMediaPerms)
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(KruzIcons.Image, contentDescription = null, tint = p.brand, modifier = Modifier.size(18.dp))
                            Text("Allow photo access", color = p.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                } else if (recentPhotos.isEmpty()) {
                    item(key = "empty_photos") {
                        Box(
                            modifier = Modifier.height(82.dp).padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("No photos on device", color = p.inkMuted, fontSize = 12.5.sp)
                        }
                    }
                } else {
                    items(recentPhotos, key = { it.id }) { entry ->
                        val uriStr = entry.uri.toString()
                        val selIdx = curMedia.indexOfFirst { !it.isVideo && it.url == uriStr }
                        val isSel = selIdx >= 0
                        Box(
                            modifier = Modifier
                                .size(82.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .border(if (isSel) 2.dp else 0.dp, if (isSel) p.brand else Color.Transparent, RoundedCornerShape(10.dp))
                                .clickable {
                                    val onlyPhotos = curMedia.filterNot { it.isVideo }
                                    if (isSel) {
                                        onSetMedia(onlyPhotos.filterNot { it.url == uriStr })
                                    } else if (onlyPhotos.size >= 4) {
                                        onToast("Up to 4 photos per post")
                                    } else {
                                        onSetMedia(onlyPhotos + PostMediaItem(url = uriStr, isVideo = false))
                                    }
                                },
                        ) {
                            DeviceMediaThumb(entry = entry, modifier = Modifier.fillMaxSize())
                            if (isSel) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(4.dp)
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(p.brand),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("${selIdx + 1}", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                item(key = "pick_video_btn") {
                    Column(
                        modifier = Modifier
                            .size(width = 96.dp, height = 74.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(p.bgCard)
                            .border(1.dp, p.borderHairline, RoundedCornerShape(10.dp))
                            .clickable(onClick = onPickVideo),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(KruzIcons.PlusBold, contentDescription = "Pick video", tint = p.inkPrimary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.height(3.dp))
                        Text("Video", color = p.inkSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (!hasVideoPerm) {
                    item(key = "perm_videos") {
                        Row(
                            modifier = Modifier
                                .height(74.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(p.bgSubtle)
                                .border(1.dp, p.borderHairline, RoundedCornerShape(10.dp))
                                .clickable(onClick = onRequestMediaPerms)
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(KruzIcons.VideoCamera, contentDescription = null, tint = p.brand, modifier = Modifier.size(18.dp))
                            Text("Allow video access", color = p.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                } else if (recentVideos.isEmpty()) {
                    item(key = "empty_videos") {
                        Box(
                            modifier = Modifier.height(74.dp).padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("No videos on device", color = p.inkMuted, fontSize = 12.5.sp)
                        }
                    }
                } else {
                    items(recentVideos, key = { it.id }) { entry ->
                        val uriStr = entry.uri.toString()
                        val isSel = curMedia.any { it.isVideo && it.url == uriStr }
                        Box(
                            modifier = Modifier
                                .size(width = 96.dp, height = 74.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .border(if (isSel) 2.dp else 0.dp, if (isSel) p.brand else Color.Transparent, RoundedCornerShape(10.dp))
                                .clickable {
                                    val clip = PostMediaItem(url = uriStr, isVideo = true, durationLabel = entry.durationLabel)
                                    onSetMedia(if (isSel) emptyList() else listOf(clip))
                                    if (!isSel) onDone()
                                },
                        ) {
                            DeviceMediaThumb(entry = entry, modifier = Modifier.fillMaxSize())
                            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)))
                            Icon(KruzIcons.PlayFill, contentDescription = null, tint = Color.White, modifier = Modifier.align(Alignment.Center).size(20.dp))
                            if (entry.durationLabel.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(5.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(Color(0xCC000000))
                                        .padding(horizontal = 5.dp, vertical = 1.dp),
                                ) {
                                    Text(entry.durationLabel, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ComposeUnsavedChangesDialog(
    isEditingScheduled: Boolean,
    isEditingDraft: Boolean,
    hasContentToSave: Boolean,
    canSubmit: Boolean,
    onSaveChanges: () -> Unit,
    onSaveDraft: () -> Unit,
    onDiscard: () -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalKruzPalette.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(p.sheetBg)
                .clickable(enabled = false) {}
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                when {
                    isEditingScheduled -> "Save changes?"
                    isEditingDraft -> "Update draft?"
                    else -> "Save draft?"
                },
                color = p.inkPrimary,
                fontSize = 17.5.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Text(
                when {
                    isEditingScheduled -> "You have unsaved edits to this scheduled post."
                    isEditingDraft -> "You have unsaved changes to this draft."
                    else -> "Save this post as a draft to finish it later."
                },
                color = p.inkSecondary,
                fontSize = 13.5.sp,
            )
            Spacer(Modifier.height(2.dp))
            if (isEditingScheduled) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .clip(CircleShape)
                        .background(if (canSubmit) p.btnSolidBg else p.bgCard)
                        .clickable(enabled = canSubmit, onClick = onSaveChanges),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Save changes", color = if (canSubmit) p.btnSolidInk else p.inkMuted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            } else if (hasContentToSave) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .clip(CircleShape)
                        .background(p.btnSolidBg)
                        .clickable(onClick = onSaveDraft),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(if (isEditingDraft) "Update draft" else "Save draft", color = p.btnSolidInk, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(CircleShape)
                    .background(p.bgCard)
                    .clickable(onClick = onDiscard),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (isEditingScheduled || isEditingDraft) "Discard changes" else "Discard",
                    color = p.crimson,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Text("Keep editing", color = p.inkSecondary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun ComposeReplyPolicySheet(
    replyPolicyKey: String,
    onSelectPolicy: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalKruzPalette.current
    KruzDraggableSheet(
        defaultHeightFraction = null,
        allowExpand = false,
        scrimMaxAlpha = 0.56f,
        sheetBg = p.sheetBg,
        topCornerRadius = 24.dp,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 6.dp, bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("Who can reply?", color = p.inkPrimary, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                "Choose who can reply to this post. Anyone mentioned can always reply.",
                color = p.inkMuted,
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
                modifier = Modifier.padding(bottom = 10.dp),
            )
            REPLY_POLICY_OPTIONS.forEach { opt ->
                val active = replyPolicyKey == opt.key
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelectPolicy(opt.key) }
                        .padding(vertical = 11.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier.size(40.dp).clip(CircleShape).background(p.brand),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(opt.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    Text(opt.title, color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    if (active) {
                        Icon(KruzIcons.CheckBold, contentDescription = "Selected", tint = p.brand, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }

}

@Composable
private fun ComposeScheduleSheet(
    isRescheduling: Boolean,
    hasExistingSchedule: Boolean,
    schedDayIdx: Int,
    schedHour: Int,
    schedMinIdx: Int,
    schedAmPm: String,
    onChangeDay: (Int) -> Unit,
    onChangeHour: (Int) -> Unit,
    onChangeMin: (Int) -> Unit,
    onToggleAmPm: () -> Unit,
    onClear: () -> Unit,
    onConfirm: (preview: String, isoUtc: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val dayOptions = remember { buildScheduleDayOptions() }
    val safeDayIdx = schedDayIdx.coerceIn(0, dayOptions.lastIndex)
    val safeMinIdx = schedMinIdx.coerceIn(0, SCHEDULE_MINUTES.lastIndex)
    val target = computeScheduleTarget(dayOptions[safeDayIdx].second, schedHour, safeMinIdx, schedAmPm)
    KruzDraggableSheet(
        defaultHeightFraction = null,
        allowExpand = false,
        scrimMaxAlpha = 0.56f,
        sheetBg = p.sheetBg,
        topCornerRadius = 24.dp,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 4.dp, bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (isRescheduling) "Reschedule post" else "Schedule post",
                    color = p.inkPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                if (hasExistingSchedule && !isRescheduling) {
                    Text(
                        "Clear",
                        color = p.crimson,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable(onClick = onClear),
                    )
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.bgSubtle).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(KruzIcons.CalendarBlank, contentDescription = null, tint = p.brand, modifier = Modifier.size(17.dp))
                    Text("Will send on ${target.preview}", color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                }
                if (target.rolledToNextDay && safeDayIdx == 0) {
                    Text(
                        "That time already passed today — moved to tomorrow.",
                        color = p.inkMuted,
                        fontSize = 11.5.sp,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Day", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    dayOptions.forEachIndexed { idx, (label, _) ->
                        val active = safeDayIdx == idx
                        Text(
                            label,
                            color = if (active) p.btnSolidInk else p.inkSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) p.btnSolidBg else p.bgCard)
                                .clickable { onChangeDay(idx) }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PollDurationStepper("Hour", schedHour, 1, 12, Modifier.weight(1f), onChangeHour)
                Column(
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(p.bgSubtle).padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("Min", color = p.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "−",
                            color = p.inkPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clickable { onChangeMin((safeMinIdx + SCHEDULE_MINUTES.size - 1) % SCHEDULE_MINUTES.size) }
                                .padding(horizontal = 6.dp),
                        )
                        Text(SCHEDULE_MINUTES[safeMinIdx], color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                        Text(
                            "+",
                            color = p.inkPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clickable { onChangeMin((safeMinIdx + 1) % SCHEDULE_MINUTES.size) }
                                .padding(horizontal = 6.dp),
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(0.9f).clip(RoundedCornerShape(12.dp)).background(p.bgSubtle).clickable(onClick = onToggleAmPm).padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("Period", color = p.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    Text(schedAmPm, color = p.brand, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(vertical = 2.dp))
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(CircleShape)
                    .background(p.btnSolidBg)
                    .clickable { onConfirm(target.preview, target.isoUtc) },
                contentAlignment = Alignment.Center,
            ) {
                Text("Confirm", color = p.btnSolidInk, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ComposeDraftsManagerSheet(
    drafts: List<PostDraftItem>,
    scheduledPosts: List<ScheduledPostItem>,
    draftsTab: Int,
    communities: List<CommunityItem> = emptyList(),
    authorName: String = "You",
    authorHandle: String = "",
    authorAvatarUrl: String? = null,
    authorIsSquare: Boolean = false,
    authorVerified: Boolean = false,
    authorIsOrg: Boolean = false,
    authorIsGov: Boolean = false,
    authorAffiliatedOrg: String? = null,
    authorAffiliatedOrgAvatarUrl: String? = null,
    onSelectTab: (Int) -> Unit,
    onLoadDraft: (PostDraftItem) -> Unit,
    onEditScheduled: (ScheduledPostItem) -> Unit,
    onToggleDraftReminder: (PostDraftItem) -> Unit,
    onDeleteDraft: (PostDraftItem) -> Unit,
    onRescheduleScheduled: (ScheduledPostItem) -> Unit,
    onPublishScheduledNow: (ScheduledPostItem) -> Unit,
    onDeleteScheduled: (ScheduledPostItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalKruzPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bgCanvas)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        KruzCenteredFeedContainer(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(p.bgCard)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(18.dp))
                    }
                    Text(
                        "Drafts & Scheduled",
                        color = p.inkPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf("Drafts (${drafts.size})", "Scheduled (${scheduledPosts.size})").forEachIndexed { idx, label ->
                        val active = draftsTab == idx
                        Column(
                            modifier = Modifier.clickable { onSelectTab(idx) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                label,
                                color = if (active) p.inkPrimary else p.inkMuted,
                                fontSize = 14.5.sp,
                                fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                                modifier = Modifier.padding(vertical = 10.dp),
                            )
                            Box(
                                modifier = Modifier
                                    .width(48.dp)
                                    .height(2.dp)
                                    .background(if (active) p.brand else Color.Transparent),
                            )
                        }
                    }
                }
                HorizontalDivider(color = p.borderHairline)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                ) {
                if (draftsTab == 0) {
                    if (drafts.isEmpty()) {
                        Box(modifier = Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                            Text("No saved drafts yet.", color = p.inkMuted, fontSize = 13.5.sp)
                        }
                    } else {
                        drafts.forEach { d ->
                            val previewTitle = d.title?.takeIf { it.isNotBlank() }
                            val previewBody = d.body.ifBlank {
                                if (d.mediaUrls.isNotEmpty()) "${d.mediaUrls.size} media attachment(s)" else "(Empty draft)"
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onLoadDraft(d) }
                                    .padding(horizontal = 18.dp, vertical = 13.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            d.kind.replaceFirstChar { it.uppercase() },
                                            color = p.brand,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(p.brand.copy(alpha = 0.14f))
                                                .padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                        if (d.threadItems.size > 1) {
                                            Text("${d.threadItems.size} posts", color = p.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                        if (!d.communitySlug.isNullOrBlank()) {
                                            Text(d.communitySlug, color = p.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        val hasReminder = d.reminderEnabled && !d.reminderAt.isNullOrBlank()
                                        Text(
                                            if (hasReminder) "Reminder On" else "Remind me",
                                            color = if (hasReminder) p.emerald else p.brand,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.clickable { onToggleDraftReminder(d) },
                                        )
                                        Text(
                                            "Edit",
                                            color = p.inkPrimary,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.clickable { onLoadDraft(d) },
                                        )
                                        Icon(
                                            KruzIcons.XBold,
                                            contentDescription = "Delete draft",
                                            tint = p.inkMuted,
                                            modifier = Modifier.size(14.dp).clickable { onDeleteDraft(d) },
                                        )
                                    }
                                }
                                if (d.kind.equals("pulse", ignoreCase = true)) {
                                    val railItems = if (d.threadItems.isNotEmpty()) {
                                        d.threadItems
                                    } else {
                                        listOf(DraftThreadItemPayload(body = d.body, mediaUrls = d.mediaUrls))
                                    }
                                    com.kruz.app.ui.components.KruzThreadPreviewRail(
                                        items = railItems,
                                        authorName = authorName,
                                        authorHandle = authorHandle,
                                        authorAvatarUrl = authorAvatarUrl,
                                        authorIsSquare = authorIsSquare,
                                        authorVerified = authorVerified,
                                        authorIsOrg = authorIsOrg,
                                        authorIsGov = authorIsGov,
                                        authorAffiliatedOrg = authorAffiliatedOrg,
                                        authorAffiliatedOrgAvatarUrl = authorAffiliatedOrgAvatarUrl,
                                        statusLabel = "Draft",
                                        pollJson = d.pollJson,
                                        linkPreview = d.linkPreview,
                                    )
                                } else {
                                    if (previewTitle != null) {
                                        Text(previewTitle, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text(previewBody, color = p.inkSecondary, fontSize = 13.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    d.linkPreview?.let { lp ->
                                        KruzLinkPreviewCard(preview = lp, compact = true)
                                    }
                                }
                                if (!d.reminderAt.isNullOrBlank()) {
                                    Text(
                                        "Reminder: ${formatUtcIsoReadable(d.reminderAt)}",
                                        color = p.emerald,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                            HorizontalDivider(color = p.borderHairline)
                        }
                    }
                } else {
                    if (scheduledPosts.isEmpty()) {
                        Box(modifier = Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                            Text("No scheduled posts yet.", color = p.inkMuted, fontSize = 13.5.sp)
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            scheduledPosts.forEach { sp ->
                                KruzScheduledPostCard(
                                    item = sp,
                                    authorName = authorName,
                                    authorHandle = authorHandle,
                                    authorAvatarUrl = authorAvatarUrl,
                                    authorIsSquare = authorIsSquare,
                                    authorVerified = authorVerified,
                                    authorIsOrg = authorIsOrg,
                                    authorIsGov = authorIsGov,
                                    authorAffiliatedOrg = authorAffiliatedOrg,
                                    authorAffiliatedOrgAvatarUrl = authorAffiliatedOrgAvatarUrl,
                                    communities = communities,
                                    onEdit = { onEditScheduled(sp) },
                                    onReschedule = { onRescheduleScheduled(sp) },
                                    onPublishNow = { onPublishScheduledNow(sp) },
                                    onDelete = { onDeleteScheduled(sp) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
}

@Composable
private fun PollDurationStepper(
    label: String,
    value: Int,
    min: Int,
    max: Int,
    modifier: Modifier = Modifier,
    onChange: (Int) -> Unit,
) {
    val p = LocalKruzPalette.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(p.bgSubtle)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label, color = p.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                "−",
                color = if (value > min) p.inkPrimary else p.inkMuted,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable(enabled = value > min) { onChange((value - 1).coerceAtLeast(min)) }.padding(horizontal = 6.dp),
            )
            Text("$value", color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                "+",
                color = if (value < max) p.inkPrimary else p.inkMuted,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable(enabled = value < max) { onChange((value + 1).coerceAtMost(max)) }.padding(horizontal = 6.dp),
            )
        }
    }
}

@Composable
private fun ComposeReelModeContent(
    reelVideoUri: Uri?,
    reelMute: Boolean,
    reelSpeed: Float,
    reelSeekMs: Long?,
    reelSeekNonce: Int,
    reelDurMs: Long,
    reelTrimStart: Float,
    reelTrimEnd: Float,
    reelFilter: String,
    frontCamera: Boolean,
    reelCamController: KruzCameraController,
    reelRecording: Boolean,
    reelRecSecs: Int,
    soundIdx: Int,
    reelReady: Boolean,
    reelShowEditor: Boolean,
    reelCaption: String,
    reelExporting: Boolean,
    reelLivePk: Boolean,
    isEditingScheduled: Boolean = false,
    scheduledLabel: String? = null,
    onOpenSchedule: () -> Unit = {},
    richTrans: VisualTransformation,
    onUpdateDuration: (Long) -> Unit,
    onSeekTo: (Long) -> Unit,
    onPickVideo: () -> Unit,
    onClose: () -> Unit,
    onCycleSound: () -> Unit,
    onFlipCamera: () -> Unit,
    onSelectFilter: (String) -> Unit,
    onToggleMute: () -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onTrimChange: (Float, Float) -> Unit,
    onCaptionChange: (String) -> Unit,
    onRetake: () -> Unit,
    onToggleEditor: () -> Unit,
    onPublishReel: () -> Unit,
    onSelectLivePk: (Boolean) -> Unit,
    onToggleRecord: () -> Unit,
    onSwitchMode: (String) -> Unit,
    onSaveDraft: () -> Unit,
) {
    val p = LocalKruzPalette.current
    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(Color(0xFF0A0B0E)), contentAlignment = Alignment.Center) {
        val isWideReel = maxWidth > maxHeight * 0.72f
        val stageW = if (isWideReel) minOf(480.dp, maxWidth, (maxHeight * 9f / 16f).coerceIn(320.dp, maxOf(320.dp, maxWidth))) else maxWidth
        Box(
            modifier = if (isWideReel) Modifier.width(stageW).fillMaxHeight().padding(vertical = 8.dp).clip(RoundedCornerShape(18.dp))
            else Modifier.fillMaxSize(),
        ) {
        if (reelVideoUri != null) {
            KruzVideoPlayer(
                videoUrl = reelVideoUri.toString(),
                isPlaying = true,
                isMuted = reelMute,
                looping = true,
                playbackSpeed = reelSpeed,
                seekToMs = reelSeekMs,
                seekNonce = reelSeekNonce,
                onTimeUpdate = { posMs, durMs ->
                    onUpdateDuration(durMs)
                    if (durMs > 1_000L && reelTrimEnd < 0.99f && posMs >= (durMs * reelTrimEnd).toLong()) {
                        onSeekTo((durMs * reelTrimStart).toLong())
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            val rScrim = kruzFilterScrimColor(reelFilter)
            if (rScrim != Color.Transparent) {
                Box(modifier = Modifier.fillMaxSize().background(rScrim))
            }
        } else {
            KruzLiveCameraView(
                frontCamera = frontCamera,
                controller = reelCamController,
                modifier = Modifier.fillMaxSize(),
            )
            if (reelRecording) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 60.dp)
                        .clip(CircleShape)
                        .background(Color(0xCC0A0B0E))
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFFF4F04)))
                    Text(
                        "${reelRecSecs / 60}:${(reelRecSecs % 60).toString().padStart(2, '0')}",
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 22.dp, bottom = 128.dp)
                    .clip(CircleShape)
                    .background(Color(0xB8141418))
                    .clickable(enabled = !reelRecording) { onPickVideo() }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text("Gallery", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(34.dp).clip(CircleShape).background(Color(0x90000000)).clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(KruzIcons.XBold, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(16.dp))
            }
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0x90000000))
                    .clickable(onClick = onCycleSound)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(KruzIcons.MusicNotesFill, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                Text(REEL_SOUNDS[soundIdx], color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (reelCaption.isNotBlank() || reelVideoUri != null) {
                    Text(
                        "Draft",
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0x90000000))
                            .clickable(onClick = onSaveDraft)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(0x90000000))
                        .clickable(onClick = onFlipCamera),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.CameraRotateFill, contentDescription = "Flip camera", tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
        }

        Column(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().kruzImeNavPadding().padding(horizontal = 18.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (reelReady) {
                if (reelShowEditor && reelVideoUri != null) {
                    KruzMediaEditToolbar(
                        isVideo = true,
                        selectedFilter = reelFilter,
                        onSelectFilter = onSelectFilter,
                        muteVideo = reelMute,
                        onToggleMute = onToggleMute,
                        videoSpeed = reelSpeed,
                        onSelectSpeed = onSelectSpeed,
                        videoDurationMs = reelDurMs,
                        trimStartFrac = reelTrimStart,
                        trimEndFrac = reelTrimEnd,
                        onTrimChange = onTrimChange,
                    )
                }
                val reelMentionQuery = activeMentionQuery(reelCaption)
                if (reelMentionQuery != null) {
                    KruzMentionSuggestions(
                        query = reelMentionQuery,
                        onSelect = { handle -> onCaptionChange(insertMentionHandle(reelCaption, handle)) },
                    )
                }
                if (scheduledLabel != null) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.Start)
                            .clip(CircleShape)
                            .background(Color(0xD91A1A20))
                            .border(1.dp, Color(0x55FF5A36), CircleShape)
                            .clickable(onClick = onOpenSchedule)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(KruzIcons.CalendarBlank, contentDescription = null, tint = p.brand, modifier = Modifier.size(13.dp))
                        Text("Scheduled: $scheduledLabel", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                com.kruz.app.ui.components.KruzRichTextField(
                    value = reelCaption,
                    onValueChange = onCaptionChange,
                    placeholder = "Write a caption for your reel...",
                    textStyle = TextStyle(color = Color.White, fontSize = 14.5.sp),
                    placeholderColor = Color(0x99FFFFFF),
                    maxLines = 6,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xD9121216))
                        .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(CircleShape)
                            .background(Color(0xD91A1A20))
                            .border(1.dp, Color(0x33FFFFFF), CircleShape)
                            .clickable {
                                val sep = if (reelCaption.isNotEmpty() && !reelCaption.endsWith(" ")) " " else ""
                                onCaptionChange("$reelCaption${sep}@")
                            }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("@ Mention", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Box(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(CircleShape)
                            .background(Color(0xD91A1A20))
                            .border(1.dp, Color(0x33FFFFFF), CircleShape)
                            .clickable {
                                val sep = if (reelCaption.isNotEmpty() && !reelCaption.endsWith(" ")) " " else ""
                                onCaptionChange("$reelCaption${sep}#")
                            }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("# Hashtag", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .height(44.dp)
                            .clip(CircleShape)
                            .border(1.dp, Color(0x55FFFFFF), CircleShape)
                            .clickable(enabled = !reelExporting, onClick = onRetake)
                            .padding(horizontal = 18.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("Retake", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                    if (reelVideoUri != null) {
                        Box(
                            modifier = Modifier
                                .height(44.dp)
                                .clip(CircleShape)
                                .background(if (reelShowEditor) p.brand else Color(0x44FFFFFF))
                                .clickable(enabled = !reelExporting, onClick = onToggleEditor)
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text("Edit", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                    }
                    Box(
                        modifier = Modifier
                            .height(44.dp)
                            .clip(CircleShape)
                            .border(1.dp, if (scheduledLabel != null) p.brand else Color(0x55FFFFFF), CircleShape)
                            .clickable(enabled = !reelExporting, onClick = onOpenSchedule)
                            .padding(horizontal = 13.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.CalendarBlank, contentDescription = "Schedule", tint = if (scheduledLabel != null) p.brand else Color.White, modifier = Modifier.size(17.dp))
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(CircleShape)
                            .background(if (reelExporting) Color(0x99FFFFFF) else Color.White)
                            .clickable(enabled = !reelExporting, onClick = onPublishReel),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            when {
                                reelExporting -> "Saving..."
                                isEditingScheduled -> "Save changes"
                                scheduledLabel != null -> "Schedule Reel"
                                else -> "Publish Reel"
                            },
                            color = Color.Black,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    listOf(false to "15s", true to "Live").forEach { (isLive, label) ->
                        Text(
                            label,
                            color = if (reelLivePk == isLive) Color.White else Color(0x8AFFFFFF),
                            fontSize = 13.5.sp,
                            fontWeight = if (reelLivePk == isLive) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.clickable(enabled = !reelRecording) { onSelectLivePk(isLive) },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Post",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable(enabled = !reelRecording) { onSwitchMode("Post") },
                    )
                    Box(
                        modifier = Modifier
                            .size(74.dp)
                            .border(4.dp, if (reelRecording) p.brand else Color.White, CircleShape)
                            .clickable(onClick = onToggleRecord),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (reelRecording) 28.dp else 58.dp)
                                .clip(if (reelRecording) RoundedCornerShape(7.dp) else CircleShape)
                                .background(p.brand),
                        )
                    }
                    Text(
                        "Squad",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { onSwitchMode("Squad") },
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun ComposeSquadBody(
    communities: List<CommunityItem>,
    selectedCommunitySlug: String,
    onSelectCommunity: (String) -> Unit,
    title: String,
    onTitleChange: (String) -> Unit,
    selectedFlair: com.kruz.app.model.CommunityFlairItem?,
    commRequireFlair: Boolean,
    commIsAdmin: Boolean,
    maskMode: Boolean,
    onMaskModeChange: (Boolean) -> Unit,
    squadBodyField: TextFieldValue,
    squadBody: String,
    onSquadBodyFieldChange: (TextFieldValue) -> Unit,
    squadMedia: List<PostMediaItem>,
    onRemoveSquadMediaAt: (Int) -> Unit,
    richTrans: androidx.compose.ui.text.input.VisualTransformation,
    onOpenFlairPicker: () -> Unit,
    onOpenManageFlairs: () -> Unit,
) {
    val p = LocalKruzPalette.current
    var showCommDropdown by remember { mutableStateOf(false) }
    val selectedComm = communities.find { it.slug == selectedCommunitySlug } ?: communities.firstOrNull()
    LaunchedEffect(communities) {
        if (selectedCommunitySlug.isBlank() && communities.isNotEmpty()) {
            onSelectCommunity(communities.first().slug)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(p.bgSubtle)
                    .clickable { showCommDropdown = !showCommDropdown }
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val cMono = selectedComm?.name?.take(2)?.uppercase()
                        ?: selectedCommunitySlug.removePrefix("k/").take(2).uppercase().ifBlank { "K/" }
                    KruzAvatar(
                        initials = cMono,
                        colorHex = selectedComm?.accentHex ?: 0xFF2E323B,
                        drawableRes = null,
                        avatarUrl = selectedComm?.avatarUrl,
                        size = 28.dp,
                    )
                    Column {
                        Text(
                            selectedComm?.slug ?: if (selectedCommunitySlug.isNotBlank()) selectedCommunitySlug else "Choose a community",
                            color = p.inkPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        if (selectedComm != null) {
                            Text(
                                "${selectedComm.name} · ${selectedComm.membersCount} members",
                                color = p.inkMuted,
                                fontSize = 11.5.sp,
                            )
                        }
                    }
                }
                Icon(
                    KruzIcons.CaretDownBold,
                    contentDescription = "Choose community",
                    tint = p.inkMuted,
                    modifier = Modifier.size(14.dp),
                )
            }
            if (showCommDropdown) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(p.bgSubtle)
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (communities.isEmpty()) {
                        Text(
                            "No communities yet. Create one in Squads first.",
                            color = p.inkMuted,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(10.dp),
                        )
                    } else {
                        communities.forEach { comm ->
                            val isSel = comm.slug == (selectedComm?.slug ?: selectedCommunitySlug)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSel) p.bgCard else Color.Transparent)
                                    .clickable {
                                        onSelectCommunity(comm.slug)
                                        showCommDropdown = false
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                    KruzAvatar(
                                        initials = comm.name.take(2).uppercase().ifBlank { "K" },
                                        colorHex = comm.accentHex,
                                        drawableRes = null,
                                        avatarUrl = comm.avatarUrl,
                                        size = 26.dp,
                                    )
                                    Column {
                                        Text(comm.slug, color = if (isSel) p.brand else p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                        Text(comm.name, color = p.inkMuted, fontSize = 11.5.sp)
                                    }
                                }
                                if (isSel) {
                                    Icon(KruzIcons.CheckBold, contentDescription = "Selected", tint = p.brand, modifier = Modifier.size(15.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
        BasicTextField(
            value = title,
            onValueChange = onTitleChange,
            textStyle = TextStyle(color = p.inkPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold),
            cursorBrush = SolidColor(p.brand),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner -> if (title.isEmpty()) Text("Title", color = p.inkMuted, fontSize = 20.sp, fontWeight = FontWeight.Bold); inner() },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectedFlair != null) {
                com.kruz.app.ui.components.KruzFlairPill(
                    name = selectedFlair.name,
                    bgColorHex = selectedFlair.bgColor,
                    textColorHex = selectedFlair.textColor,
                    emoji = selectedFlair.emoji,
                    modOnly = selectedFlair.modOnly,
                    onClick = onOpenFlairPicker,
                )
                Text(
                    "Change",
                    color = p.inkMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable(onClick = onOpenFlairPicker),
                )
            } else {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (commRequireFlair && !maskMode) p.brand.copy(alpha = 0.14f) else p.bgSubtle)
                        .border(
                            1.dp,
                            if (commRequireFlair && !maskMode) p.brand.copy(alpha = 0.45f) else p.borderHairline,
                            CircleShape,
                        )
                        .clickable(onClick = onOpenFlairPicker)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        KruzIcons.Hash,
                        contentDescription = null,
                        tint = if (commRequireFlair && !maskMode) p.brand else p.inkSecondary,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        if (commRequireFlair && !maskMode) "Add tag (required)" else "Add flair & tag",
                        color = if (commRequireFlair && !maskMode) p.brand else p.inkSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            if (commIsAdmin && selectedCommunitySlug.isNotBlank()) {
                Text(
                    "+ Manage tags",
                    color = p.inkMuted,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onOpenManageFlairs)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(p.bgSubtle)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(KruzIcons.EyeSlash, contentDescription = null, tint = p.inkSecondary, modifier = Modifier.size(18.dp))
                Text("Anonymous (Mask Mode)", color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            KruzSwitch(checked = maskMode, onCheckedChange = onMaskModeChange)
        }
        com.kruz.app.ui.components.KruzRichTextField(
            value = squadBodyField,
            onValueChange = onSquadBodyFieldChange,
            placeholder = "Body text (optional)",
            textStyle = TextStyle(color = p.inkPrimary, fontSize = 15.5.sp, lineHeight = 22.sp),
            placeholderColor = p.inkMuted,
            maxLines = 14,
            modifier = Modifier.fillMaxWidth().heightIn(min = if (squadMedia.isNotEmpty()) 36.dp else 110.dp),
        )
        if (squadMedia.isNotEmpty()) {
            KruzMediaGrid(
                media = squadMedia,
                maxHeightDp = 188.dp,
                onRemoveAt = onRemoveSquadMediaAt,
            )
        }
    }
}

@Composable
private fun ComposeSquadFlairDialogs(
    showFlairPicker: Boolean,
    showManageFlairs: Boolean,
    selectedCommunitySlug: String,
    communityFlairs: List<com.kruz.app.model.CommunityFlairItem>,
    selectedFlairId: String?,
    commRequireFlair: Boolean,
    maskMode: Boolean,
    commIsAdmin: Boolean,
    onSelectFlair: (com.kruz.app.model.CommunityFlairItem?) -> Unit,
    onOpenManage: () -> Unit,
    onDismissPicker: () -> Unit,
    onFlairsUpdated: (List<com.kruz.app.model.CommunityFlairItem>, Boolean) -> Unit,
    onToast: (String) -> Unit,
    onDismissManage: () -> Unit,
) {
    if (showFlairPicker && selectedCommunitySlug.isNotBlank()) {
        com.kruz.app.ui.components.KruzFlairPickerDialog(
            communitySlug = selectedCommunitySlug,
            flairs = communityFlairs,
            selectedFlairId = selectedFlairId,
            requirePostFlair = commRequireFlair && !maskMode,
            isAdmin = commIsAdmin,
            onSelect = onSelectFlair,
            onOpenManage = onOpenManage,
            onDismiss = onDismissPicker,
        )
    }
    if (showManageFlairs && selectedCommunitySlug.isNotBlank()) {
        com.kruz.app.ui.components.KruzManageFlairsDialog(
            communitySlug = selectedCommunitySlug,
            initialFlairs = communityFlairs,
            initialRequirePostFlair = commRequireFlair,
            onUpdated = onFlairsUpdated,
            onToast = onToast,
            onDismiss = onDismissManage,
        )
    }
}
