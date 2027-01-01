package com.kruz.app.ui.components

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.model.KruzEditHistoryVersion
import com.kruz.app.model.PostMediaItem
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class KruzEditTarget(
    val kind: String, // "pulse", "squad", "reel", "comment"
    val id: String,
    val postId: String? = null,
    val body: String = "",
    val title: String? = null,
    val flair: String? = null,
    val soundTitle: String? = null,
    val mediaItems: List<PostMediaItem> = emptyList(),
    val linkPreview: KruzLinkPreview? = null,
    val editCount: Int = 0,
)

data class KruzEditSavedResult(
    val kind: String,
    val id: String,
    val postId: String? = null,
    val body: String,
    val title: String? = null,
    val flair: String? = null,
    val soundTitle: String? = null,
    val mediaItems: List<PostMediaItem> = emptyList(),
    val linkPreview: KruzLinkPreview? = null,
    val editedAt: String? = null,
    val editCount: Int = 0,
)

private val EDIT_REEL_SOUNDS = listOf("Original audio", "Trending Lagos beat", "Campus vibes", "Chill lo-fi")

/** Premium+ content editor for Pulse posts, Squad posts, Reels, Comments, and Replies (including media). */
@Composable
fun KruzEditContentSheet(
    target: KruzEditTarget,
    onSaved: (KruzEditSavedResult) -> Unit,
    onClose: () -> Unit,
    onToast: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val isComment = target.kind == "comment"
    val isSquad = target.kind == "squad"
    val isReel = target.kind == "reel"
    val editsRemaining = (10 - target.editCount).coerceAtLeast(0)
    val maxChars = if (isComment) 1200 else 2000

    var body by remember(target.id) { mutableStateOf(target.body) }
    var title by remember(target.id) { mutableStateOf(target.title.orEmpty()) }
    var linkPreview by remember(target.id) { mutableStateOf(target.linkPreview) }
    var dismissedPreviewUrls by remember(target.id) { mutableStateOf(emptySet<String>()) }
    var fetchingPreview by remember(target.id) { mutableStateOf(false) }

    LaunchedEffect(body, dismissedPreviewUrls, isComment, isReel) {
        if (isComment || isReel) return@LaunchedEffect
        val detected = kruzExtractFirstUrl(body) ?: return@LaunchedEffect
        if (!kruzShouldAutoFetchPreview(detected)) return@LaunchedEffect
        if (detected in dismissedPreviewUrls) return@LaunchedEffect
        if (linkPreview?.url == detected) return@LaunchedEffect
        kotlinx.coroutines.delay(550)
        fetchingPreview = true
        val fetched = KruzSupabaseClient.fetchLinkPreview(detected)
        fetchingPreview = false
        if (fetched != null) linkPreview = fetched
    }
    var flair by remember(target.id) { mutableStateOf(target.flair.orEmpty()) }
    var soundTitle by remember(target.id) { mutableStateOf(target.soundTitle ?: "Original audio") }
    var media by remember(target.id) { mutableStateOf(target.mediaItems) }
    var saving by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val mediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val mime = ctx.contentResolver.getType(uri).orEmpty().lowercase()
        val isVideo = mime.startsWith("video/")
        val nextItem = PostMediaItem(
            resId = null,
            url = uri.toString(),
            isVideo = isVideo,
        )
        media = when {
            isComment || isReel -> listOf(nextItem)
            media.size >= 4 -> media.dropLast(1) + nextItem
            else -> media + nextItem
        }
    }

    val canSave = !saving && when {
        isReel -> media.isNotEmpty() || body.isNotBlank()
        isSquad -> title.isNotBlank() || body.isNotBlank() || media.isNotEmpty()
        else -> body.isNotBlank() || media.isNotEmpty()
    }

    BackHandler(onBack = onClose)

    Box(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
    KruzCenteredFeedContainer(modifier = Modifier.fillMaxSize(), maxWidth = 680.dp) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bgCanvas)
            .statusBarsPadding()
            .kruzImeNavPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(p.bgCard)
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkPrimary, modifier = Modifier.size(16.dp))
                }
                Column {
                    Text(
                        when (target.kind) {
                            "squad" -> "Edit squad post"
                            "reel" -> "Edit reel"
                            "comment" -> "Edit reply"
                            else -> "Edit post"
                        },
                        color = p.inkPrimary,
                        fontSize = 16.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        "Editable within 15 min · History saved",
                        color = p.inkMuted,
                        fontSize = 11.5.sp,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .height(34.dp)
                    .clip(CircleShape)
                    .background(if (canSave) p.brand else p.bgCard)
                    .clickable(enabled = canSave) {
                        saving = true
                        errorMsg = null
                        scope.launch {
                            val uploaded = mutableListOf<PostMediaItem>()
                            for (item in media.take(if (isComment || isReel) 1 else 4)) {
                                val u = item.url.orEmpty()
                                if (u.startsWith("content://") || u.startsWith("file://")) {
                                    val pubUrl = KruzSupabaseClient.uploadMediaUri(
                                        context = ctx,
                                        folder = if (isComment) "comments" else "posts",
                                        uriString = u,
                                        isVideo = item.isVideo,
                                    )
                                    if (!pubUrl.isNullOrBlank()) {
                                        uploaded.add(item.copy(url = pubUrl))
                                    } else {
                                        errorMsg = "Media upload failed"
                                        saving = false
                                        return@launch
                                    }
                                } else if (u.isNotBlank()) {
                                    uploaded.add(item)
                                }
                            }

                            if (isComment) {
                                val hadMedia = target.mediaItems.isNotEmpty()
                                val firstUrl = uploaded.firstOrNull()?.url
                                val res = KruzSupabaseClient.editOwnComment(
                                    commentId = target.id,
                                    body = body.trim(),
                                    mediaUrl = firstUrl,
                                    clearMedia = hadMedia && firstUrl.isNullOrBlank(),
                                )
                                res.onSuccess { obj ->
                                    onSaved(
                                        KruzEditSavedResult(
                                            kind = target.kind,
                                            id = target.id,
                                            postId = target.postId,
                                            body = obj.optString("body", body.trim()),
                                            mediaItems = uploaded,
                                            editedAt = KruzSupabaseClient.optClean(obj, "edited_at"),
                                            editCount = obj.optInt("edit_count", target.editCount + 1),
                                        ),
                                    )
                                    onToast("Updated")
                                    onClose()
                                }.onFailure { err ->
                                    errorMsg = err.message ?: "Could not update reply."
                                }
                            } else {
                                val mediaJson = JSONArray().apply {
                                    uploaded.forEach { m ->
                                        put(
                                            JSONObject()
                                                .put("url", m.url)
                                                .put("type", if (m.isVideo) "video" else "image"),
                                        )
                                    }
                                }
                                val res = KruzSupabaseClient.editOwnPost(
                                    postId = target.id,
                                    body = body.trim(),
                                    title = if (isSquad) title.trim() else null,
                                    mediaJson = mediaJson,
                                    flair = if (isSquad) flair.trim() else null,
                                    soundTitle = if (isReel) soundTitle else null,
                                    linkPreviewJson = linkPreview?.toJsonObject(),
                                    clearLinkPreview = linkPreview == null && target.linkPreview != null,
                                )
                                res.onSuccess { obj ->
                                    onSaved(
                                        KruzEditSavedResult(
                                            kind = target.kind,
                                            id = target.id,
                                            postId = target.postId,
                                            body = obj.optString("body", body.trim()),
                                            title = if (isSquad) KruzSupabaseClient.optClean(obj, "title") ?: title.trim() else null,
                                            flair = if (isSquad) KruzSupabaseClient.optClean(obj, "flair") else null,
                                            soundTitle = if (isReel) soundTitle else null,
                                            mediaItems = uploaded,
                                            linkPreview = KruzLinkPreview.fromJson(obj.optJSONObject("link_preview_json")) ?: linkPreview,
                                            editedAt = KruzSupabaseClient.optClean(obj, "edited_at"),
                                            editCount = obj.optInt("edit_count", target.editCount + 1),
                                        ),
                                    )
                                    onToast("Updated")
                                    onClose()
                                }.onFailure { err ->
                                    errorMsg = err.message ?: "Could not save edits."
                                }
                            }
                            saving = false
                        }
                    }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (saving) "Saving..." else "Save",
                    color = if (canSave) Color.White else p.inkMuted,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = p.borderHairline)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!errorMsg.isNullOrBlank()) {
                Text(
                    errorMsg!!,
                    color = p.crimson,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(p.crimson.copy(alpha = 0.12f))
                        .padding(12.dp),
                )
            }
            if (isSquad) {
                BasicTextField(
                    value = title,
                    onValueChange = { if (it.length <= 160) title = it },
                    textStyle = TextStyle(color = p.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold),
                    cursorBrush = SolidColor(p.brand),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(p.bgSubtle)
                        .padding(14.dp),
                    decorationBox = { inner ->
                        if (title.isEmpty()) Text("Post title", color = p.inkMuted, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        inner()
                    },
                )
                BasicTextField(
                    value = flair,
                    onValueChange = { if (it.length <= 40) flair = it },
                    textStyle = TextStyle(color = p.inkPrimary, fontSize = 13.5.sp),
                    cursorBrush = SolidColor(p.brand),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(p.bgSubtle)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    decorationBox = { inner ->
                        if (flair.isEmpty()) Text("Tag / flair (optional)", color = p.inkMuted, fontSize = 13.5.sp)
                        inner()
                    },
                )
            }

            val mentionQ = activeMentionQuery(body)
            if (mentionQ != null) {
                KruzMentionSuggestions(
                    query = mentionQ,
                    onSelect = { handle -> body = insertMentionHandle(body, handle) },
                )
            }

            BasicTextField(
                value = body,
                onValueChange = { if (it.length <= maxChars) body = it },
                textStyle = TextStyle(color = p.inkPrimary, fontSize = 15.5.sp, lineHeight = 22.sp),
                cursorBrush = SolidColor(p.brand),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(p.bgSubtle)
                    .padding(14.dp),
                decorationBox = { inner ->
                    if (body.isEmpty()) {
                        Text(
                            if (isReel) "Add a caption (optional)..." else "Update your text...",
                            color = p.inkMuted,
                            fontSize = 15.5.sp,
                        )
                    }
                    inner()
                },
            )

            if (!isComment && !isReel && fetchingPreview && linkPreview == null) {
                Text("Loading link preview…", color = p.inkMuted, fontSize = 12.sp)
            }
            val currentLp = linkPreview
            if (!isComment && !isReel && currentLp != null) {
                KruzLinkPreviewCard(
                    preview = currentLp,
                    compact = true,
                    onRemove = {
                        val typed = kruzExtractFirstUrl(body)
                        dismissedPreviewUrls = dismissedPreviewUrls + listOfNotNull(currentLp.url, typed)
                        linkPreview = null
                    },
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "@ Mention",
                    color = p.inkPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(p.bgCard)
                        .clickable {
                            val sep = if (body.isNotEmpty() && !body.endsWith(" ")) " " else ""
                            body = "$body${sep}@"
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
                Text(
                    "# Hashtag",
                    color = p.inkPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(p.bgCard)
                        .clickable {
                            val sep = if (body.isNotEmpty() && !body.endsWith(" ")) " " else ""
                            body = "$body${sep}#"
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
                Text(
                    if (isReel) "Replace media" else if (media.isEmpty()) "Add media" else "Add / replace",
                    color = p.brand,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(p.brand.copy(alpha = 0.14f))
                        .clickable {
                            mediaPicker.launch(
                                PickVisualMediaRequest(
                                    if (isComment) ActivityResultContracts.PickVisualMedia.ImageOnly
                                    else ActivityResultContracts.PickVisualMedia.ImageAndVideo,
                                ),
                            )
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
                Spacer(Modifier.weight(1f))
                Text("${body.length}/$maxChars", color = p.inkMuted, fontSize = 11.5.sp)
            }

            if (isReel) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EDIT_REEL_SOUNDS.forEach { s ->
                        val active = s == soundTitle
                        Text(
                            s,
                            color = if (active) Color.White else p.inkSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) p.brand else p.bgCard)
                                .clickable { soundTitle = s }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            if (media.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    media.forEachIndexed { idx, m ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(p.bgCard),
                        ) {
                            KruzMediaImage(
                                resId = m.resId,
                                url = m.url,
                                contentDescription = "Attachment",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xCC0C0C0E))
                                    .clickable { media = media.filterIndexed { i, _ -> i != idx } },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(KruzIcons.XBold, contentDescription = "Remove media", tint = Color.White, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
        }
    }
    }
    }
}

/** X-style public Version History viewer for edited posts, squads, reels, comments, and replies. */
@Composable
fun KruzEditHistorySheet(
    kind: String, // "post" or "comment"
    id: String,
    title: String = "Edit history",
    onOpenProfile: (String) -> Unit = {},
    onClose: () -> Unit,
) {
    val p = LocalKruzPalette.current
    var loading by remember(kind, id) { mutableStateOf(true) }
    var errorMsg by remember(kind, id) { mutableStateOf<String?>(null) }
    var versions by remember(kind, id) { mutableStateOf<List<KruzEditHistoryVersion>>(emptyList()) }

    BackHandler(onBack = onClose)

    LaunchedEffect(kind, id) {
        loading = true
        errorMsg = null
        val res = if (kind == "comment") KruzSupabaseClient.getCommentEditHistory(id)
        else KruzSupabaseClient.getPostEditHistory(id)
        res.onSuccess { obj ->
            val list = mutableListOf<KruzEditHistoryVersion>()
            obj.optJSONObject("latest")?.let { cur ->
                val mediaArr = cur.optJSONArray("media_json")
                val parsedMedia = buildList {
                    if (mediaArr != null) {
                        for (i in 0 until mediaArr.length()) {
                            val mo = mediaArr.optJSONObject(i) ?: continue
                            val u = KruzSupabaseClient.optClean(mo, "url") ?: continue
                            add(PostMediaItem(resId = null, url = u, isVideo = mo.optString("type") == "video"))
                        }
                    } else {
                        KruzSupabaseClient.optClean(cur, "media_url")?.let { add(PostMediaItem(resId = null, url = it, isVideo = false)) }
                    }
                }
                list.add(
                    KruzEditHistoryVersion(
                        versionNumber = cur.optInt("version_number", 1),
                        isLatest = true,
                        body = cur.optString("body"),
                        title = KruzSupabaseClient.optClean(cur, "title"),
                        flair = KruzSupabaseClient.optClean(cur, "flair"),
                        soundTitle = KruzSupabaseClient.optClean(cur, "sound_title"),
                        mediaItems = parsedMedia,
                        editedAt = cur.optString("edited_at"),
                    ),
                )
            }
            val arr = obj.optJSONArray("versions") ?: obj.optJSONArray("history")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val v = arr.optJSONObject(i) ?: continue
                    val mediaArr = v.optJSONArray("media_json")
                    val parsedMedia = buildList {
                        if (mediaArr != null) {
                            for (j in 0 until mediaArr.length()) {
                                val mo = mediaArr.optJSONObject(j) ?: continue
                                val u = KruzSupabaseClient.optClean(mo, "url") ?: continue
                                add(PostMediaItem(resId = null, url = u, isVideo = mo.optString("type") == "video"))
                            }
                        } else {
                            KruzSupabaseClient.optClean(v, "media_url")?.let { add(PostMediaItem(resId = null, url = it, isVideo = false)) }
                        }
                    }
                    list.add(
                        KruzEditHistoryVersion(
                            versionNumber = v.optInt("version_number", i + 1),
                            isLatest = false,
                            body = v.optString("body"),
                            title = KruzSupabaseClient.optClean(v, "title"),
                            flair = KruzSupabaseClient.optClean(v, "flair"),
                            soundTitle = KruzSupabaseClient.optClean(v, "sound_title"),
                            mediaItems = parsedMedia,
                            editedAt = v.optString("edited_at").ifBlank { v.optString("created_at") },
                        ),
                    )
                }
            }
            versions = list
        }.onFailure {
            errorMsg = it.message ?: "Could not load edit history."
        }
        loading = false
    }

    Box(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
    KruzCenteredFeedContainer(modifier = Modifier.fillMaxSize(), maxWidth = 680.dp) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bgCanvas)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(p.bgCard)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(18.dp))
            }
            Text(title, color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
        }
        HorizontalDivider(thickness = 0.5.dp, color = p.borderHairline)

        when {
            loading -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = p.brand, strokeWidth = 2.5.dp)
            }
            errorMsg != null -> Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(errorMsg!!, color = p.inkMuted, fontSize = 14.sp)
            }
            versions.isEmpty() -> Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text("No previous versions recorded.", color = p.inkMuted, fontSize = 14.sp)
            }
            else -> LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(versions, key = { "${it.isLatest}-${it.versionNumber}-${it.editedAt}" }) { v ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(p.bgSubtle)
                            .border(
                                1.dp,
                                if (v.isLatest) p.brand.copy(alpha = 0.45f) else p.borderHairline,
                                RoundedCornerShape(16.dp),
                            )
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                if (v.isLatest) "Latest version" else "Version ${v.versionNumber}",
                                color = if (v.isLatest) p.brand else p.inkSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            if (v.editedAt.isNotBlank()) {
                                Text(v.editedAt.take(16).replace("T", " "), color = p.inkMuted, fontSize = 11.5.sp)
                            }
                        }
                        if (!v.title.isNullOrBlank()) {
                            Text(v.title, color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                        if (v.body.isNotBlank()) {
                            KruzRichText(
                                text = v.body,
                                color = p.inkPrimary,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                onMentionClick = { h -> onClose(); onOpenProfile(h) },
                            )
                        }
                        if (v.mediaItems.isNotEmpty()) {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                v.mediaItems.forEach { m ->
                                    KruzMediaImage(
                                        resId = m.resId,
                                        url = m.url,
                                        contentDescription = "Version media",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(120.dp)
                                            .clip(RoundedCornerShape(12.dp)),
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
    }
}
