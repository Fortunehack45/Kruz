package com.kruz.app.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.location.Geocoder
import android.location.LocationManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.model.ChatAttachment
import com.kruz.app.model.PulsePostItem
import com.kruz.app.model.SquadThreadItem
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** Real AAC `.m4a` voice note recorder using Android `MediaRecorder`. */
class KruzVoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outFile: File? = null
    private var startedAtMs: Long = 0L

    fun start(): Boolean = runCatching {
        cancel()
        val f = File(context.cacheDir, "kruz_vn_${System.currentTimeMillis()}.m4a")
        val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        mr.setAudioSource(MediaRecorder.AudioSource.MIC)
        mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        mr.setAudioEncodingBitRate(64_000)
        mr.setAudioSamplingRate(44_100)
        mr.setOutputFile(f.absolutePath)
        mr.prepare()
        mr.start()
        recorder = mr
        outFile = f
        startedAtMs = System.currentTimeMillis()
        true
    }.getOrElse {
        cancel()
        false
    }

    fun elapsedSec(): Int =
        if (startedAtMs == 0L) 0 else ((System.currentTimeMillis() - startedAtMs) / 1000L).toInt().coerceAtLeast(0)

    fun stopAndRead(): Pair<ByteArray, String>? {
        val mr = recorder ?: return null
        val f = outFile ?: return null
        val secs = ((System.currentTimeMillis() - startedAtMs) / 1000L).toInt().coerceAtLeast(1)
        val durLabel = "${secs / 60}:${(secs % 60).toString().padStart(2, '0')}"
        recorder = null
        outFile = null
        startedAtMs = 0L
        return runCatching {
            mr.stop()
            mr.release()
            val bytes = if (f.exists()) f.readBytes() else ByteArray(0)
            runCatching { f.delete() }
            if (bytes.isEmpty()) null else bytes to durLabel
        }.getOrElse {
            runCatching { mr.release() }
            runCatching { f.delete() }
            null
        }
    }

    fun cancel() {
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        recorder = null
        runCatching { outFile?.delete() }
        outFile = null
        startedAtMs = 0L
    }
}

/**
 * Reliable remote/local voice note player backed by Media3 `ExoPlayer`
 * (supports `.m4a` AAC and `.webm` Opus seamlessly across API 24+).
 */
class KruzVoicePlayer(private val appContext: Context? = null) {
    companion object {
        private val activePlayers = java.util.Collections.synchronizedSet(mutableSetOf<KruzVoicePlayer>())

        fun stopAll() {
            val snapshot = synchronized(activePlayers) { activePlayers.toList() }
            snapshot.forEach { it.stop() }
        }
    }

    private var exo: androidx.media3.exoplayer.ExoPlayer? = null
    private var lastUrl: String? = null
    private var currentListener: androidx.media3.common.Player.Listener? = null
    var activeId: String? = null
        private set
    var isPlaying: Boolean = false
        private set
    var isBuffering: Boolean = false
        private set
    var playbackSpeed: Float = 1.0f
        private set

    fun play(msgId: String, url: String, onFinished: () -> Unit) {
        val ctx = appContext
        if (ctx != null) {
            // If same voice note is already loaded & paused, resume from current position
            if (activeId == msgId && exo != null && lastUrl == url) {
                runCatching {
                    val player = exo!!
                    if (player.playbackState == androidx.media3.common.Player.STATE_ENDED) {
                        player.seekTo(0L)
                    }
                    player.playWhenReady = true
                    player.play()
                    isPlaying = true
                    return
                }
            }
            stop()
            activeId = msgId
            lastUrl = url
            activePlayers.add(this)
            runCatching {
                val audioAttrs = androidx.media3.common.AudioAttributes.Builder()
                    .setUsage(androidx.media3.common.C.USAGE_MEDIA)
                    .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_SPEECH)
                    .build()
                val player = androidx.media3.exoplayer.ExoPlayer.Builder(ctx)
                    .setAudioAttributes(audioAttrs, true)
                    .setHandleAudioBecomingNoisy(true)
                    .build()
                val listener = object : androidx.media3.common.Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        isBuffering = playbackState == androidx.media3.common.Player.STATE_BUFFERING
                        if (playbackState == androidx.media3.common.Player.STATE_ENDED) {
                            isPlaying = false
                            isBuffering = false
                            activeId = null
                            lastUrl = null
                            activePlayers.remove(this@KruzVoicePlayer)
                            onFinished()
                        }
                    }

                    override fun onIsPlayingChanged(playing: Boolean) {
                        isPlaying = playing
                    }

                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        isPlaying = false
                        isBuffering = false
                        if (activeId == msgId) {
                            activeId = null
                            lastUrl = null
                        }
                        activePlayers.remove(this@KruzVoicePlayer)
                        onFinished()
                    }
                }
                currentListener = listener
                player.addListener(listener)
                player.setPlaybackSpeed(playbackSpeed)
                player.setMediaItem(androidx.media3.common.MediaItem.fromUri(url))
                player.prepare()
                player.playWhenReady = true
                isBuffering = true
                isPlaying = true
                exo = player
            }.onFailure {
                activeId = null
                lastUrl = null
                isPlaying = false
                isBuffering = false
                activePlayers.remove(this)
                onFinished()
            }
            return
        }

        // Legacy fallback when constructed without Context
        stop()
        activeId = msgId
        lastUrl = url
        activePlayers.add(this)
        runCatching {
            val mpFallback = MediaPlayer().apply {
                setDataSource(url)
                setOnPreparedListener { it.start(); this@KruzVoicePlayer.isPlaying = true }
                setOnCompletionListener {
                    this@KruzVoicePlayer.isPlaying = false
                    if (activeId == msgId) activeId = null
                    activePlayers.remove(this@KruzVoicePlayer)
                    onFinished()
                }
                setOnErrorListener { _, _, _ ->
                    this@KruzVoicePlayer.isPlaying = false
                    if (activeId == msgId) activeId = null
                    activePlayers.remove(this@KruzVoicePlayer)
                    onFinished()
                    true
                }
                prepareAsync()
            }
            legacyMp = mpFallback
        }.onFailure {
            activeId = null
            isPlaying = false
            activePlayers.remove(this)
            onFinished()
        }
    }

    private var legacyMp: MediaPlayer? = null

    fun pause() {
        runCatching {
            exo?.pause()
            legacyMp?.pause()
        }
        isPlaying = false
    }

    fun toggle(msgId: String, url: String, onFinished: () -> Unit): Boolean {
        return if (activeId == msgId && isPlaying) {
            pause()
            false
        } else {
            play(msgId, url, onFinished)
            true
        }
    }

    fun seekToFraction(fraction: Float) {
        val f = fraction.coerceIn(0f, 1f)
        runCatching {
            val e = exo
            if (e != null && e.duration > 0L) {
                e.seekTo((e.duration * f).toLong())
                return
            }
            val lm = legacyMp
            if (lm != null && lm.duration > 0) {
                lm.seekTo((lm.duration * f).toInt())
            }
        }
    }

    fun cycleSpeed(): Float {
        playbackSpeed = when {
            playbackSpeed < 1.25f -> 1.5f
            playbackSpeed < 1.75f -> 2.0f
            else -> 1.0f
        }
        runCatching { exo?.setPlaybackSpeed(playbackSpeed) }
        return playbackSpeed
    }

    fun currentPositionMs(): Long = runCatching {
        exo?.currentPosition?.coerceAtLeast(0L) ?: legacyMp?.currentPosition?.toLong()?.coerceAtLeast(0L) ?: 0L
    }.getOrDefault(0L)

    fun durationMs(): Long = runCatching {
        val d = exo?.duration ?: legacyMp?.duration?.toLong() ?: 0L
        if (d > 0L) d else 0L
    }.getOrDefault(0L)

    fun progress(): Float {
        val d = durationMs()
        if (d <= 0L) return 0f
        return (currentPositionMs().toFloat() / d.toFloat()).coerceIn(0f, 1f)
    }

    fun stop() {
        activePlayers.remove(this)
        runCatching {
            val e = exo
            currentListener?.let { e?.removeListener(it) }
            e?.stop()
            e?.release()
        }
        currentListener = null
        exo = null
        runCatching { legacyMp?.stop() }
        runCatching { legacyMp?.release() }
        legacyMp = null
        activeId = null
        lastUrl = null
        isPlaying = false
        isBuffering = false
    }
}

@SuppressLint("MissingPermission")
suspend fun resolveLastKnownLocation(context: Context): Triple<String, String, Pair<Double, Double>>? =
    withContext(Dispatchers.IO) {
        runCatching {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return@withContext null
            val loc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
                ?: return@withContext null
            val lat = loc.latitude
            val lng = loc.longitude
            var label = "Current Location"
            var address = String.format(Locale.US, "%.4f, %.4f", lat, lng)
            runCatching {
                @Suppress("DEPRECATION")
                val list = Geocoder(context, Locale.getDefault()).getFromLocation(lat, lng, 1)
                val a = list?.firstOrNull()
                if (a != null) {
                    label = a.featureName?.takeIf { it.isNotBlank() && !it.all { c -> c.isDigit() } }
                        ?: a.subLocality
                        ?: a.locality
                        ?: "Current Location"
                    address = listOfNotNull(a.thoroughfare, a.subLocality, a.locality, a.adminArea)
                        .distinct()
                        .joinToString(", ")
                        .ifBlank { address }
                }
            }
            Triple(label, address, lat to lng)
        }.getOrNull()
    }

/** Clean Kruz Location attachment sheet with real GPS lookup & custom campus pin input. */
@Composable
fun KruzChatLocationSheet(
    campus: String,
    hasLocationPerm: Boolean,
    onRequestPerm: () -> Unit,
    onSendLocation: (ChatAttachment) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val ctx = LocalContext.current
    var label by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var coords by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var loadingGps by remember { mutableStateOf(false) }

    LaunchedEffect(hasLocationPerm) {
        if (hasLocationPerm && coords == null) {
            loadingGps = true
            resolveLastKnownLocation(ctx)?.let { (l, a, c) ->
                if (label.isBlank()) label = l
                if (address.isBlank()) address = a
                coords = c
            }
            loadingGps = false
        }
    }

    KruzDraggableSheet(onDismiss = onDismiss, defaultHeightFraction = null, allowExpand = false) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Share Location", color = p.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkMuted, modifier = Modifier.size(18.dp).clickable(onClick = onDismiss))
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(p.brand.copy(alpha = 0.12f))
                    .border(1.dp, p.brand.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                    .clickable {
                        if (!hasLocationPerm) onRequestPerm()
                        else coords?.let { (lat, lng) ->
                            onSendLocation(
                                ChatAttachment(
                                    kind = "location",
                                    label = label.ifBlank { "Current Location" },
                                    address = address.ifBlank { String.format(Locale.US, "%.4f, %.4f", lat, lng) },
                                    lat = lat,
                                    lng = lng,
                                ),
                            )
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier.size(36.dp).clip(CircleShape).background(p.brand),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.MapPin, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        when {
                            !hasLocationPerm -> "Use current GPS location"
                            loadingGps -> "Getting location..."
                            coords != null -> "Send current location (${label.ifBlank { "GPS" }})"
                            else -> "Enter a place below"
                        },
                        color = p.inkPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        if (address.isNotBlank()) address else "Tap to allow location access",
                        color = p.inkMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            BasicTextField(
                value = label,
                onValueChange = { label = it },
                textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold),
                cursorBrush = SolidColor(p.brand),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(p.bgCard)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                decorationBox = { inner ->
                    if (label.isEmpty()) Text("Place name (e.g. Main Library, $campus)", color = p.inkMuted, fontSize = 14.sp)
                    inner()
                },
            )

            BasicTextField(
                value = address,
                onValueChange = { address = it },
                textStyle = TextStyle(color = p.inkPrimary, fontSize = 13.5.sp),
                cursorBrush = SolidColor(p.brand),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(p.bgCard)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                decorationBox = { inner ->
                    if (address.isEmpty()) Text("Address or landmark (optional)", color = p.inkMuted, fontSize = 13.5.sp)
                    inner()
                },
            )

            val canSend = label.isNotBlank() || coords != null
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(CircleShape)
                    .background(if (canSend) p.btnSolidBg else p.bgCard)
                    .clickable(enabled = canSend) {
                        onSendLocation(
                            ChatAttachment(
                                kind = "location",
                                label = label.trim().ifBlank { "Shared Location" },
                                address = address.trim().ifBlank { campus },
                                lat = coords?.first,
                                lng = coords?.second,
                            ),
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text("Send location", color = if (canSend) p.btnSolidInk else p.inkMuted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Real Post picker sheet letting users share strictly their OWN Pulse or Squad posts into a DM/group chat. */
@Composable
fun KruzChatPostPickerSheet(
    posts: List<PulsePostItem>,
    squads: List<SquadThreadItem>,
    currentUserHandle: String = "",
    currentUserName: String = "",
    onPick: (ChatAttachment) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalKruzPalette.current
    var query by remember { mutableStateOf("") }
    val q = query.trim().lowercase()
    val meHandle = currentUserHandle.trim().lowercase().removePrefix("@").removePrefix("u/")
    val meName = currentUserName.trim().lowercase()

    fun isMine(handle: String, authorName: String = ""): Boolean {
        val cleanH = handle.trim().lowercase().removePrefix("@").removePrefix("u/")
        val cleanN = authorName.trim().lowercase()
        return when {
            meHandle.isNotBlank() && cleanH.isNotBlank() -> cleanH == meHandle
            meName.isNotBlank() && cleanN.isNotBlank() -> cleanN == meName
            else -> true
        }
    }

    val entries = remember(posts, squads, q, meHandle, meName) {
        val pulseItems = posts.filter {
            isMine(it.handle, it.authorName) &&
                (q.isEmpty() || it.body.lowercase().contains(q) || it.authorName.lowercase().contains(q) || it.handle.lowercase().contains(q))
        }.take(25).map { post ->
            val firstMedia = post.effectiveMedia.firstOrNull()
            ChatAttachment(
                kind = "post",
                postId = post.id,
                postKind = "pulse",
                authorName = post.authorName,
                authorHandle = post.handle,
                authorAvatarUrl = post.avatarUrl,
                authorIsSquare = post.isSquareAvatar,
                authorVerified = post.verified,
                authorIsGov = post.isGov,
                authorAffiliatedOrg = post.affiliatedOrg,
                authorAffiliatedOrgAvatarUrl = post.affiliatedOrgAvatarUrl,
                body = post.body.ifBlank { post.space?.title ?: "Post" },
                mediaUrl = firstMedia?.thumbnailUrl ?: firstMedia?.url,
                isVideo = firstMedia?.isVideo == true,
            )
        }
        val squadItems = squads.filter {
            !it.anonymousMask && isMine(it.author) &&
                (q.isEmpty() || it.title.lowercase().contains(q) || it.body.lowercase().contains(q) || it.community.lowercase().contains(q))
        }.take(15).map { sq ->
            val firstMedia = sq.effectiveMedia.firstOrNull()
            ChatAttachment(
                kind = "post",
                postId = sq.id,
                postKind = "squad",
                authorName = sq.community,
                authorHandle = sq.author,
                authorAvatarUrl = sq.communityAvatarUrl ?: sq.authorAvatarUrl,
                authorIsSquare = sq.authorIsSquare,
                authorVerified = sq.authorVerified,
                authorIsGov = sq.authorIsGov,
                authorAffiliatedOrg = sq.affiliatedOrg,
                authorAffiliatedOrgAvatarUrl = sq.affiliatedOrgAvatarUrl,
                body = sq.title.ifBlank { sq.body },
                mediaUrl = firstMedia?.thumbnailUrl ?: firstMedia?.url,
                isVideo = firstMedia?.isVideo == true,
            )
        }
        pulseItems + squadItems
    }

    // Snug bottom sheet that wraps content cleanly with zero empty trailing whitespace
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x88000000))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(p.sheetBg)
                .clickable(enabled = false) {}
                .kruzImeNavPadding()
                .padding(bottom = 10.dp),
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 4.dp)
                    .size(width = 38.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(p.inkMuted.copy(alpha = 0.35f))
                    .align(Alignment.CenterHorizontally),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Share a post", color = p.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkMuted, modifier = Modifier.size(18.dp).clickable(onClick = onDismiss))
            }
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp),
                cursorBrush = SolidColor(p.brand),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(p.bgCard)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                decorationBox = { inner ->
                    if (query.isEmpty()) Text("Search your posts...", color = p.inkMuted, fontSize = 14.sp)
                    inner()
                },
            )
            Spacer(Modifier.height(6.dp))
            HorizontalDivider(thickness = 0.5.dp, color = p.borderHairline)
            if (entries.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 20.dp), contentAlignment = Alignment.Center) {
                    Text("You haven't posted anything yet", color = p.inkMuted, fontSize = 13.5.sp)
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    items(entries, key = { "${it.postKind}-${it.postId}" }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(item) }
                                .padding(horizontal = 16.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            KruzAvatar(
                                initials = (item.authorName ?: "K").take(2).uppercase(),
                                colorHex = 0xFF2E323B,
                                drawableRes = null,
                                avatarUrl = item.authorAvatarUrl,
                                size = 34.dp,
                                isSquare = item.authorIsSquare,
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(item.authorName ?: "User", color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (item.authorVerified) VerifiedBadge(size = 11.5.dp, isOrg = item.authorIsSquare, isGov = item.authorIsGov)
                                    if (!item.authorAffiliatedOrg.isNullOrBlank()) {
                                        KruzAffiliateBadge(orgName = item.authorAffiliatedOrg, avatarUrl = item.authorAffiliatedOrgAvatarUrl, size = 12.dp)
                                    }
                                    Text(
                                        if (item.postKind == "squad") "Squad" else "Post",
                                        color = p.brand,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                Text(item.body.orEmpty(), color = p.inkSecondary, fontSize = 12.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            if (!item.mediaUrl.isNullOrBlank()) {
                                Box(
                                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF14161C)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    KruzMediaImage(
                                        resId = null,
                                        url = item.mediaUrl,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    if (item.isVideo) {
                                        Icon(KruzIcons.PlayFill, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = p.borderHairline)
                    }
                }
            }
        }
    }
}
