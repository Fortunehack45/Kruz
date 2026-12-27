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
import androidx.compose.ui.focus.onFocusChanged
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
import com.kruz.app.model.PostMediaItem
import com.kruz.app.model.PulsePostItem
import com.kruz.app.model.QuotedPostSnapshot
import com.kruz.app.ui.components.KruzAffiliateBadge
import com.kruz.app.ui.components.KruzAvatar
import com.kruz.app.ui.components.KruzCameraController
import com.kruz.app.ui.components.KruzDraggableSheet
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.KruzLiveCameraView
import com.kruz.app.ui.components.KruzMediaEditToolbar
import com.kruz.app.ui.components.KruzMediaGrid
import com.kruz.app.ui.components.KruzMediaImage
import com.kruz.app.ui.components.KruzVideoPlayer
import com.kruz.app.ui.components.kruzFilterScrimColor
import com.kruz.app.ui.components.trimMp4Video
import com.kruz.app.ui.components.KruzMentionSuggestions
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
    ReplyPolicyOption("mentioned", "Only accounts you mention", "Only accounts you mention can reply", KruzIcons.At),
)

private val SCHEDULE_DAYS = listOf("Today", "Tomorrow", "Mon", "Tue", "Wed", "Thu", "Fri")
private val SCHEDULE_MINUTES = listOf("00", "15", "30", "45")

private data class ScheduledPostEntry(
    val id: String,
    val text: String,
    val whenLabel: String,
)

data class ComposeThreadEntry(
    val text: String,
    @DrawableRes val mediaRes: Int? = null,
    val mediaItems: List<PostMediaItem> = emptyList(),
) {
    val resolvedMedia: List<PostMediaItem>
        get() = if (mediaItems.isNotEmpty()) mediaItems else mediaRes?.let { listOf(PostMediaItem(it)) } ?: emptyList()
}

private data class ComposeThreadDraft(
    val id: String,
    val field: TextFieldValue = TextFieldValue(""),
    val mediaItems: List<PostMediaItem> = emptyList(),
) {
    val text: String get() = this.field.text
}

private val RICH_INPUT_REGEX = Regex("(^|[\\s(\\[\"'])(([@#])[A-Za-z0-9_]{1,32})")

private fun richInputTransformation(brandColor: Color): VisualTransformation = VisualTransformation { raw ->
    val annotated = buildAnnotatedString {
        append(raw.text)
        RICH_INPUT_REGEX.findAll(raw.text).forEach { m ->
            val g = m.groups[2] ?: return@forEach
            addStyle(
                SpanStyle(color = brandColor, fontWeight = FontWeight.SemiBold),
                start = g.range.first,
                end = g.range.last + 1,
            )
        }
    }
    TransformedText(annotated, OffsetMapping.Identity)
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
    ) -> Unit = { _, _, _, _, _, _ -> },
    onCreateReel: (caption: String, sound: String, isLivePk: Boolean, videoUri: String?) -> Unit = { _, _, _, _ -> },
    onCreateSquad: (String, String, Boolean, List<PostMediaItem>, String) -> Unit = { _, _, _, _, _ -> },
    onOpenCreateSpace: (() -> Unit)? = null,
    onToast: (String) -> Unit = {},
    onClose: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val selfInitials = userHandle.trim().take(2).uppercase().ifBlank { "K" }
    var mode by remember { mutableStateOf(if (quotedPost != null) "Post" else initialMode) }
    var replyPolicyKey by remember { mutableStateOf("everyone") }
    var showReplyPolicySheet by remember { mutableStateOf(false) }

    var threadItems by remember(initialMediaRes, initialThreadDrafts) {
        mutableStateOf(
            if (!initialThreadDrafts.isNullOrEmpty()) {
                initialThreadDrafts.mapIndexed { i, e -> ComposeThreadDraft("t-$i", textFieldValueAtEnd(e.text), e.resolvedMedia) }
            } else {
                listOf(ComposeThreadDraft("t-0", TextFieldValue(""), initialMediaRes?.let { listOf(PostMediaItem(it)) } ?: emptyList()))
            },
        )
    }
    var activeThreadIdx by remember(initialThreadDrafts) { mutableIntStateOf(0) }
    var title by remember { mutableStateOf("") }
    var squadBodyField by remember { mutableStateOf(TextFieldValue("")) }
    val squadBody = squadBodyField.text
    var selectedCommunitySlug by remember(communities) {
        mutableStateOf(communities.firstOrNull()?.slug ?: "k/general")
    }
    var squadMedia by remember { mutableStateOf(listOf<PostMediaItem>()) }
    var maskMode by remember { mutableStateOf(false) }
    var showGallery by remember { mutableStateOf(false) }
    var galleryTab by remember { mutableStateOf("photos") } // "photos" | "videos"
    var recentPhotos by remember { mutableStateOf<List<DeviceMediaEntry>>(emptyList()) }
    var recentVideos by remember { mutableStateOf<List<DeviceMediaEntry>>(emptyList()) }
    var hasPhotoPerm by remember { mutableStateOf(KruzDeviceGallery.hasMediaReadPermission(ctx, wantVideo = false)) }
    var hasVideoPerm by remember { mutableStateOf(KruzDeviceGallery.hasMediaReadPermission(ctx, wantVideo = true)) }
    var reelVideoUri by remember { mutableStateOf<Uri?>(null) }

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
    var scheduledLabel by remember { mutableStateOf<String?>(null) }
    var scheduledPosts by remember { mutableStateOf(listOf<ScheduledPostEntry>()) }

    var locationTag by remember { mutableStateOf<String?>(null) }
    var drafts by remember { mutableStateOf(listOf<String>()) }
    var showDrafts by remember { mutableStateOf(false) }
    var draftsTab by remember { mutableIntStateOf(0) } // 0 = Drafts, 1 = Scheduled

    // Reel capture & pre-post edit state
    var soundIdx by remember { mutableIntStateOf(0) }
    var frontCamera by remember { mutableStateOf(false) }
    var reelReady by remember { mutableStateOf(false) }
    var reelCaption by remember { mutableStateOf("") }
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

    val canSubmit = when (mode) {
        "Squad" -> title.isNotBlank()
        "Reel" -> true
        else -> (threadItems.any { it.text.isNotBlank() || it.mediaItems.isNotEmpty() } || quotedPost != null) && threadItems.all { it.text.length <= 280 }
    }
    val charCount = activeItem.text.length
    val charRatio = (charCount.toFloat() / 280f).coerceIn(0f, 1f)
    val ringColor = if (charCount > 280) p.crimson else if (charCount > 240) p.amber else p.brand
    val richTrans = remember(p.brand) { richInputTransformation(p.brand) }

    BackHandler(enabled = showDrafts || showReplyPolicySheet || showScheduleSheet) {
        when {
            showReplyPolicySheet -> showReplyPolicySheet = false
            showScheduleSheet -> showScheduleSheet = false
            else -> showDrafts = false
        }
    }

    fun submitAll() {
        when (mode) {
            "Squad" -> {
                onCreateSquad(title.trim(), squadBody.trim(), maskMode, squadMedia, selectedCommunitySlug.ifBlank { "k/general" })
                onClose()
            }
            "Reel" -> {
                onCreateReel(
                    reelCaption.trim().ifBlank { "Fresh clip" },
                    REEL_SOUNDS[soundIdx],
                    reelLivePk,
                    reelVideoUri?.toString(),
                )
                onClose()
            }
            else -> {
                val sched = scheduledLabel
                if (sched != null) {
                    scheduledPosts = listOf(
                        ScheduledPostEntry(
                            id = "sch-${System.currentTimeMillis()}",
                            text = mainText.trim().ifBlank { "Scheduled post" },
                            whenLabel = sched,
                        ),
                    ) + scheduledPosts
                    onToast("Scheduled for $sched")
                    onClose()
                    return
                }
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
                )
                onClose()
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
        if (mode == "Reel") {
            Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0A0B0E))) {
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
                            if (durMs > 0L && reelDurMs != durMs) reelDurMs = durMs
                            if (durMs > 1_000L && reelTrimEnd < 0.99f && posMs >= (durMs * reelTrimEnd).toLong()) {
                                reelSeekMs = (durMs * reelTrimStart).toLong()
                                reelSeekNonce += 1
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
                            .clickable(enabled = !reelRecording) {
                                videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                            }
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
                            .clickable { soundIdx = (soundIdx + 1) % REEL_SOUNDS.size }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(KruzIcons.MusicNotesFill, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                        Text(REEL_SOUNDS[soundIdx], color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0x90000000))
                            .clickable {
                                frontCamera = !frontCamera
                                onToast(if (frontCamera) "Switched to front camera" else "Switched to rear camera")
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.CameraRotateFill, contentDescription = "Flip camera", tint = Color.White, modifier = Modifier.size(18.dp))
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
                                onSelectFilter = { reelFilter = it },
                                muteVideo = reelMute,
                                onToggleMute = { reelMute = !reelMute },
                                videoSpeed = reelSpeed,
                                onSelectSpeed = { reelSpeed = it },
                                videoDurationMs = reelDurMs,
                                trimStartFrac = reelTrimStart,
                                trimEndFrac = reelTrimEnd,
                                onTrimChange = { s, e -> reelTrimStart = s; reelTrimEnd = e },
                            )
                        }
                        val reelMentionQuery = activeMentionQuery(reelCaption)
                        if (reelMentionQuery != null) {
                            KruzMentionSuggestions(
                                query = reelMentionQuery,
                                onSelect = { handle -> reelCaption = insertMentionHandle(reelCaption, handle) },
                            )
                        }
                        BasicTextField(
                            value = reelCaption,
                            onValueChange = { reelCaption = it },
                            textStyle = TextStyle(color = Color.White, fontSize = 14.5.sp),
                            cursorBrush = SolidColor(Color.White),
                            visualTransformation = richTrans,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xD9121216))
                                .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(12.dp))
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            decorationBox = { inner -> if (reelCaption.isEmpty()) Text("Write a caption for your reel...", color = Color(0x99FFFFFF), fontSize = 14.5.sp); inner() },
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                modifier = Modifier
                                    .height(44.dp)
                                    .clip(CircleShape)
                                    .border(1.dp, Color(0x55FFFFFF), CircleShape)
                                    .clickable(enabled = !reelExporting) {
                                        reelReady = false
                                        reelVideoUri = null
                                        reelShowEditor = false
                                        reelFilter = "Original"
                                        reelMute = false
                                        reelSpeed = 1f
                                        reelTrimStart = 0f
                                        reelTrimEnd = 1f
                                    }
                                    .padding(horizontal = 18.dp),
                                contentAlignment = Alignment.Center,
                            ) { Text("Retake", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                            if (reelVideoUri != null) {
                                Box(
                                    modifier = Modifier
                                        .height(44.dp)
                                        .clip(CircleShape)
                                        .background(if (reelShowEditor) p.brand else Color(0x44FFFFFF))
                                        .clickable(enabled = !reelExporting) { reelShowEditor = !reelShowEditor }
                                        .padding(horizontal = 16.dp),
                                    contentAlignment = Alignment.Center,
                                ) { Text("Edit", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .clip(CircleShape)
                                    .background(if (reelExporting) Color(0x99FFFFFF) else Color.White)
                                    .clickable(enabled = !reelExporting) {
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
                                contentAlignment = Alignment.Center,
                            ) { Text(if (reelExporting) "Saving..." else "Publish Reel", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            listOf(false to "15s", true to "Live").forEach { (isLive, label) ->
                                Text(
                                    label,
                                    color = if (reelLivePk == isLive) Color.White else Color(0x8AFFFFFF),
                                    fontSize = 13.5.sp,
                                    fontWeight = if (reelLivePk == isLive) FontWeight.Bold else FontWeight.Medium,
                                    modifier = Modifier.clickable(enabled = !reelRecording) { reelLivePk = isLive },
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
                                modifier = Modifier.clickable(enabled = !reelRecording) { mode = "Post" },
                            )
                            Box(
                                modifier = Modifier
                                    .size(74.dp)
                                    .border(4.dp, if (reelRecording) p.brand else Color.White, CircleShape)
                                    .clickable {
                                        if (reelRecording) {
                                            reelRecording = false
                                            reelCamController.stopVideoRecording { file ->
                                                if (file != null) {
                                                    reelVideoUri = Uri.fromFile(file)
                                                    reelReady = true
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
                                modifier = Modifier.clickable { mode = "Squad" },
                            )
                        }
                    }
                }
            }
        } else {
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
                            modifier = Modifier.clickable(onClick = onClose),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            if (mode == "Post") {
                                val count = drafts.size + scheduledPosts.size
                                Text(
                                    if (count > 0) "Drafts ($count)" else "Drafts",
                                    color = p.inkSecondary,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.clickable {
                                        if (mainText.isNotBlank()) {
                                            drafts = listOf(mainText.trim()) + drafts.filter { it != mainText.trim() }
                                            onToast("Saved to Drafts")
                                        } else {
                                            draftsTab = if (scheduledPosts.isNotEmpty() && drafts.isEmpty()) 1 else 0
                                            showDrafts = true
                                        }
                                    },
                                )
                            }
                            Text(
                                when {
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
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min)
                                    .alpha(dimAlpha)
                                    .clickable { activeThreadIdx = idx },
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Column(
                                    modifier = Modifier.width(40.dp).fillMaxHeight(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    KruzAvatar(selfInitials, 0xFF2E323B, userAvatarRes, isSelfAvatar = true, size = if (idx == 0) 40.dp else 34.dp)
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 6.dp, bottom = 4.dp)
                                            .width(2.dp)
                                            .weight(1f)
                                            .background(p.borderStrong, CircleShape),
                                    )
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
                                    BasicTextField(
                                        value = item.field,
                                        onValueChange = { next ->
                                            activeThreadIdx = idx
                                            threadItems = threadItems.mapIndexed { i, old -> if (i == idx) old.copy(field = next) else old }
                                        },
                                        textStyle = TextStyle(color = p.inkPrimary, fontSize = 16.sp, lineHeight = 22.sp),
                                        cursorBrush = SolidColor(p.brand),
                                        visualTransformation = richTrans,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .onFocusChanged { if (it.isFocused) activeThreadIdx = idx }
                                            .heightIn(min = if (hasBelow) 24.dp else if (idx == 0) 44.dp else 28.dp),
                                        decorationBox = { inner ->
                                            if (item.text.isEmpty()) {
                                                Text(
                                                    if (idx == 0) {
                                                        if (quotedPost != null) "Add a comment..."
                                                        else if (addPoll) "Ask a question..."
                                                        else "What's happening?"
                                                    } else "Add to this thread...",
                                                    color = p.inkMuted,
                                                    fontSize = 16.sp,
                                                )
                                            }
                                            inner()
                                        },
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

                                    // Item-0-only attachments (Quote, Poll, Location) stay anchored to post #1
                                    if (idx == 0) {
                                        if (quotedPost != null) {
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
                                                Text(quotedPost.body, color = p.inkSecondary, fontSize = 13.5.sp, lineHeight = 19.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                                val previewMedia = quotedPost.effectiveMedia
                                                if (previewMedia.isNotEmpty()) {
                                                    KruzMediaGrid(media = previewMedia, maxHeightDp = 172.dp)
                                                }
                                            }
                                        }

                                        if (addPoll) {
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
                                                                        pollOpts = pollOpts.mapIndexed { pIdx, old -> if (pIdx == i) next else old }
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
                                                                    pollOpts = pollOpts.filterIndexed { pIdx, _ -> pIdx != i }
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
                                                        modifier = Modifier.clickable { pollOpts = pollOpts + "" },
                                                    )
                                                }

                                                HorizontalDivider(color = p.borderHairline)

                                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                        Text("Poll length", color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                                        Text(formatPollDuration(pollDays, pollHours, pollMinutes), color = p.brand, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                                    }
                                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        PollDurationStepper("Days", pollDays, 0, 7, Modifier.weight(1f)) { pollDays = it }
                                                        PollDurationStepper("Hours", pollHours, 0, 23, Modifier.weight(1f)) { pollHours = it }
                                                        PollDurationStepper("Min", pollMinutes, if (pollDays == 0 && pollHours == 0) 5 else 0, 59, Modifier.weight(1f)) { pollMinutes = it }
                                                    }
                                                }

                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(top = 2.dp)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .clickable { addPoll = false }
                                                        .padding(vertical = 8.dp),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Text("Remove poll", color = p.crimson, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                                }
                                            }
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
                        var showCommDropdown by remember { mutableStateOf(false) }
                        val selectedComm = communities.find { it.slug == selectedCommunitySlug } ?: communities.firstOrNull()
                        LaunchedEffect(communities) {
                            if (selectedCommunitySlug.isBlank() && communities.isNotEmpty()) {
                                selectedCommunitySlug = communities.first().slug
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            // Clear borderless community picker card for Squads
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
                                                            selectedCommunitySlug = comm.slug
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
                                onValueChange = { title = it },
                                textStyle = TextStyle(color = p.inkPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold),
                                cursorBrush = SolidColor(p.brand),
                                modifier = Modifier.fillMaxWidth(),
                                decorationBox = { inner -> if (title.isEmpty()) Text("Title", color = p.inkMuted, fontSize = 20.sp, fontWeight = FontWeight.Bold); inner() },
                            )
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
                                KruzSwitch(checked = maskMode, onCheckedChange = { maskMode = it })
                            }
                            BasicTextField(
                                value = squadBodyField,
                                onValueChange = { squadBodyField = it },
                                textStyle = TextStyle(color = p.inkPrimary, fontSize = 15.5.sp, lineHeight = 22.sp),
                                cursorBrush = SolidColor(p.brand),
                                visualTransformation = richTrans,
                                modifier = Modifier.fillMaxWidth().heightIn(min = if (squadMedia.isNotEmpty()) 36.dp else 110.dp),
                                decorationBox = { inner ->
                                    if (squadBody.isEmpty()) Text("Body text (optional)", color = p.inkMuted, fontSize = 15.5.sp)
                                    inner()
                                },
                            )
                            if (squadMedia.isNotEmpty()) {
                                KruzMediaGrid(
                                    media = squadMedia,
                                    maxHeightDp = 188.dp,
                                    onRemoveAt = { ri -> squadMedia = squadMedia.filterIndexed { i, _ -> i != ri } },
                                )
                            }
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

                if (showGallery && (mode == "Post" || mode == "Squad")) {
                    val curMedia = if (mode == "Post") activeItem.mediaItems else squadMedia
                    val photoCount = curMedia.count { !it.isVideo }
                    fun setCurMedia(next: List<PostMediaItem>) {
                        if (mode == "Post") {
                            threadItems = threadItems.mapIndexed { i, old -> if (i == safeActiveIdx) old.copy(mediaItems = next) else old }
                            if (next.isNotEmpty() && safeActiveIdx == 0) addPoll = false
                        } else {
                            squadMedia = next
                        }
                    }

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
                                            .clickable { galleryTab = key }
                                            .padding(horizontal = 11.dp, vertical = 5.dp),
                                    )
                                }
                            }
                            Text(
                                "Done",
                                color = p.brand,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { showGallery = false },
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
                                            .clickable {
                                                photoMultiPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                            },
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
                                                .clickable { mediaPermLauncher.launch(KruzDeviceGallery.requiredMediaPermissions()) }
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
                                                        setCurMedia(onlyPhotos.filterNot { it.url == uriStr })
                                                    } else if (onlyPhotos.size >= 4) {
                                                        onToast("Up to 4 photos per post")
                                                    } else {
                                                        setCurMedia(onlyPhotos + PostMediaItem(url = uriStr, isVideo = false))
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
                                            .clickable {
                                                videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                                            },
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
                                                .clickable { mediaPermLauncher.launch(KruzDeviceGallery.requiredMediaPermissions()) }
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
                                                    setCurMedia(if (isSel) emptyList() else listOf(clip))
                                                    if (!isSel) showGallery = false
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

        // X-style "Who can reply?" Draggable Bottom Sheet
        if (showReplyPolicySheet) {
            KruzDraggableSheet(
                defaultHeightFraction = null,
                allowExpand = false,
                scrimMaxAlpha = 0.56f,
                sheetBg = p.sheetBg,
                topCornerRadius = 24.dp,
                onDismiss = { showReplyPolicySheet = false },
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 6.dp, bottom = 22.dp),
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
                                .clickable {
                                    replyPolicyKey = opt.key
                                    showReplyPolicySheet = false
                                }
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

        // X-style "Schedule post" Draggable Bottom Sheet
        if (showScheduleSheet) {
            val preview = "${SCHEDULE_DAYS[schedDayIdx]}, $schedHour:${SCHEDULE_MINUTES[schedMinIdx]} $schedAmPm"
            KruzDraggableSheet(
                defaultHeightFraction = null,
                allowExpand = false,
                scrimMaxAlpha = 0.56f,
                sheetBg = p.sheetBg,
                topCornerRadius = 24.dp,
                onDismiss = { showScheduleSheet = false },
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 4.dp, bottom = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Schedule post", color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                        if (scheduledLabel != null) {
                            Text(
                                "Clear",
                                color = p.crimson,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clickable {
                                    scheduledLabel = null
                                    showScheduleSheet = false
                                },
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.bgSubtle).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(KruzIcons.CalendarBlank, contentDescription = null, tint = p.brand, modifier = Modifier.size(17.dp))
                        Text("Will send on $preview", color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Day", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SCHEDULE_DAYS.forEachIndexed { idx, label ->
                                val active = schedDayIdx == idx
                                Text(
                                    label,
                                    color = if (active) p.btnSolidInk else p.inkSecondary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (active) p.btnSolidBg else p.bgCard)
                                        .clickable { schedDayIdx = idx }
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PollDurationStepper("Hour", schedHour, 1, 12, Modifier.weight(1f)) { schedHour = it }
                        Column(
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(p.bgSubtle).padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text("Min", color = p.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text("−", color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { schedMinIdx = (schedMinIdx + 3) % 4 }.padding(horizontal = 6.dp))
                                Text(SCHEDULE_MINUTES[schedMinIdx], color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                                Text("+", color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { schedMinIdx = (schedMinIdx + 1) % 4 }.padding(horizontal = 6.dp))
                            }
                        }
                        Column(
                            modifier = Modifier.weight(0.9f).clip(RoundedCornerShape(12.dp)).background(p.bgSubtle).clickable { schedAmPm = if (schedAmPm == "AM") "PM" else "AM" }.padding(horizontal = 10.dp, vertical = 8.dp),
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
                            .height(46.dp)
                            .clip(CircleShape)
                            .background(p.btnSolidBg)
                            .clickable {
                                scheduledLabel = preview
                                showScheduleSheet = false
                                onToast("Post scheduled for $preview")
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Confirm", color = p.btnSolidInk, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Drafts + Scheduled Posts Sheet
        if (showDrafts) {
            KruzDraggableSheet(
                defaultHeightFraction = null,
                allowExpand = false,
                scrimMaxAlpha = 0.56f,
                sheetBg = p.sheetBg,
                topCornerRadius = 24.dp,
                onDismiss = { showDrafts = false },
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            listOf("Drafts (${drafts.size})", "Scheduled (${scheduledPosts.size})").forEachIndexed { idx, label ->
                                val active = draftsTab == idx
                                Text(
                                    label,
                                    color = if (active) p.inkPrimary else p.inkMuted,
                                    fontSize = 15.sp,
                                    fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    modifier = Modifier.clickable { draftsTab = idx },
                                )
                            }
                        }
                        Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkMuted, modifier = Modifier.size(18.dp).clickable { showDrafts = false })
                    }
                    HorizontalDivider(color = p.borderHairline)
                    if (draftsTab == 0) {
                        if (drafts.isEmpty()) {
                            Box(modifier = Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                                Text("No saved drafts yet.", color = p.inkMuted, fontSize = 13.5.sp)
                            }
                        } else {
                            drafts.forEach { d ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        threadItems = listOf(ComposeThreadDraft("t-draft", textFieldValueAtEnd(d)))
                                        activeThreadIdx = 0
                                        showDrafts = false
                                    }.padding(horizontal = 18.dp, vertical = 14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(d, color = p.inkPrimary, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                    Icon(KruzIcons.XBold, contentDescription = "Delete draft", tint = p.inkMuted, modifier = Modifier.size(14.dp).clickable { drafts = drafts.filter { it != d } })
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
                            scheduledPosts.forEach { sp ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(sp.whenLabel, color = p.brand, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        Text(sp.text, color = p.inkPrimary, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    Icon(KruzIcons.XBold, contentDescription = "Cancel scheduled", tint = p.inkMuted, modifier = Modifier.size(14.dp).clickable { scheduledPosts = scheduledPosts.filterNot { it.id == sp.id } })
                                }
                                HorizontalDivider(color = p.borderHairline)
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
