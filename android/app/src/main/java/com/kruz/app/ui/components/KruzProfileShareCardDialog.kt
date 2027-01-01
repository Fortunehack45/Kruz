package com.kruz.app.ui.components

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import com.kruz.app.ui.theme.KruzPalette
import com.kruz.app.ui.theme.LocalKruzPalette
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.graphics.PathParser
import androidx.core.view.WindowCompat
import com.kruz.app.util.KruzBarcodeEncoder
import com.kruz.app.util.KruzPassVideoEncoder
import com.kruz.app.util.KruzQrEncoder
import com.kruz.app.util.KruzShareHelper
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val STAGE_W = 780f

private tailrec fun Context.findKruzActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findKruzActivity()
    else -> null
}

@Suppress("DEPRECATION")
private val PassNoFontPadStyle = TextStyle(
    platformStyle = PlatformTextStyle(includeFontPadding = false),
)
private const val STAGE_H = 1068f
private const val PASS_PNG_W = 2340
private const val PASS_PNG_H = 3204
private const val VIDEO_FPS = 30
private const val VIDEO_SECONDS = 5
private const val VIDEO_BITRATE = 10_000_000

private const val EXES_SEAL_PATH_DATA =
    "M20.396 11c-.018-.646-.215-1.275-.57-1.816-.354-.54-.852-.972-1.438-1.246.223-.607.27-1.264.14-1.897-.131-.634-.437-1.218-.882-1.687-.47-.445-1.053-.75-1.687-.882-.633-.13-1.29-.083-1.897.14-.273-.587-.704-1.086-1.245-1.44S11.647 1.62 11 1.604c-.646.017-1.273.213-1.813.568s-.969.854-1.24 1.44c-.608-.223-1.267-.272-1.902-.14-.635.13-1.22.436-1.69.882-.445.47-.749 1.055-.878 1.688-.13.633-.08 1.29.144 1.896-.587.274-1.087.705-1.443 1.245-.356.54-.555 1.17-.574 1.817.02.647.218 1.276.574 1.817.356.54.856.972 1.443 1.245-.224.606-.274 1.263-.144 1.896.13.634.433 1.218.877 1.688.47.443 1.054.747 1.687.878.633.132 1.29.084 1.897-.136.274.586.705 1.084 1.246 1.439.54.354 1.17.551 1.816.569.647-.016 1.276-.213 1.817-.567s.972-.854 1.245-1.44c.604.239 1.266.296 1.903.164.636-.132 1.22-.447 1.68-.907.46-.46.776-1.044.908-1.681s.075-1.299-.165-1.903c.586-.274 1.084-.705 1.439-1.246.354-.54.551-1.17.569-1.816z"
private const val EXES_CHECK_PATH_DATA = "M9.662 14.85l-3.429-3.428 1.293-1.302 2.072 2.072 4.4-4.794 1.347 1.246z"
private const val GLINT_PATH_DATA = "M6.2 3.8 L6.8 5.4 L8.4 6.0 L6.8 6.6 L6.2 8.2 L5.6 6.6 L4.0 6.0 L5.6 5.4 Z"

enum class KruzPassFinish(
    val id: String,
    val label: String,
    val swatch: Color,
    val lowerBg: Color,
    val ink: Color,
    val muted: Color,
    val outline: Color,
    val divider: Color,
    val seamDash: Color,
    val primaryBtnBg: Color,
    val primaryBtnInk: Color,
    val qrColor: Color,
    val logoFill: Color,
    val logoEye: Color,
    val lowerBgHex: Int,
    val inkHex: Int,
    val mutedHex: Int,
    val dividerHex: Int,
    val seamDashHex: Int,
    val qrHex: Int,
    val logoFillHex: Int,
    val logoEyeHex: Int,
    val specularPeak: Float,
) {
    FLAME(
        id = "flame",
        label = "Flame",
        swatch = Color(0xFFFF4F04),
        lowerBg = Color(0xFFFF4F04),
        ink = Color(0xFF0C0C0E),
        muted = Color(0xA80C0C0E),
        outline = Color(0x380C0C0E),
        divider = Color(0x210C0C0E),
        seamDash = Color(0x2E0C0C0E),
        primaryBtnBg = Color(0xFF0C0C0E),
        primaryBtnInk = Color.White,
        qrColor = Color(0xFF0C0C0E),
        logoFill = Color(0xFFFF4F04),
        logoEye = Color.White,
        lowerBgHex = 0xFFFF4F04.toInt(),
        inkHex = 0xFF0C0C0E.toInt(),
        mutedHex = 0xA80C0C0E.toInt(),
        dividerHex = 0x210C0C0E,
        seamDashHex = 0x2E0C0C0E,
        qrHex = 0xFF0C0C0E.toInt(),
        logoFillHex = 0xFFFF4F04.toInt(),
        logoEyeHex = 0xFFFFFFFF.toInt(),
        specularPeak = 0.16f,
    ),
    OBSIDIAN(
        id = "obsidian",
        label = "Obsidian",
        swatch = Color(0xFF1A1A20),
        lowerBg = Color(0xFF141418),
        ink = Color(0xFFF5F5F7),
        muted = Color(0x94F5F5F7),
        outline = Color(0x33FFFFFF),
        divider = Color(0x1FFFFFFF),
        seamDash = Color(0x29FFFFFF),
        primaryBtnBg = Color(0xFFFF4F04),
        primaryBtnInk = Color.White,
        qrColor = Color(0xFFF5F5F7),
        logoFill = Color(0xFF141418),
        logoEye = Color.White,
        lowerBgHex = 0xFF141418.toInt(),
        inkHex = 0xFFF5F5F7.toInt(),
        mutedHex = 0x94F5F5F7.toInt(),
        dividerHex = 0x1FFFFFFF,
        seamDashHex = 0x29FFFFFF,
        qrHex = 0xFFF5F5F7.toInt(),
        logoFillHex = 0xFF141418.toInt(),
        logoEyeHex = 0xFFFFFFFF.toInt(),
        specularPeak = 0.08f,
    ),
    CHALK(
        id = "chalk",
        label = "Chalk",
        swatch = Color(0xFFECEBE6),
        lowerBg = Color(0xFFECEBE6),
        ink = Color(0xFF0C0C0E),
        muted = Color(0x940C0C0E),
        outline = Color(0x330C0C0E),
        divider = Color(0x1F0C0C0E),
        seamDash = Color(0x290C0C0E),
        primaryBtnBg = Color(0xFF0C0C0E),
        primaryBtnInk = Color.White,
        qrColor = Color(0xFF0C0C0E),
        logoFill = Color(0xFFD2D0C7),
        logoEye = Color(0xFF0C0C0E),
        lowerBgHex = 0xFFECEBE6.toInt(),
        inkHex = 0xFF0C0C0E.toInt(),
        mutedHex = 0x940C0C0E.toInt(),
        dividerHex = 0x1F0C0C0E,
        seamDashHex = 0x290C0C0E,
        qrHex = 0xFF0C0C0E.toInt(),
        logoFillHex = 0xFFD2D0C7.toInt(),
        logoEyeHex = 0xFF0C0C0E.toInt(),
        specularPeak = 0.34f,
    );

    companion object {
        fun fromId(raw: String?): KruzPassFinish = when (raw?.trim()?.lowercase(Locale.US)) {
            "obsidian" -> OBSIDIAN
            "chalk" -> CHALK
            else -> FLAME
        }
    }
}

private fun compactPassCount(n: Int): String {
    val safe = n.coerceAtLeast(0)
    return when {
        safe >= 1_000_000 -> {
            val v = safe / 1_000_000.0
            val fmt = if (safe >= 10_000_000) String.format(Locale.US, "%.0f", v) else String.format(Locale.US, "%.1f", v)
            "${fmt.removeSuffix(".0")}M"
        }
        safe >= 1_000 -> {
            val v = safe / 1_000.0
            val fmt = if (safe >= 10_000) String.format(Locale.US, "%.0f", v) else String.format(Locale.US, "%.1f", v)
            "${fmt.removeSuffix(".0")}K"
        }
        else -> safe.toString()
    }
}

private fun computeInitials(name: String, handle: String): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    if (parts.size >= 2) {
        return "${parts.first().first()}${parts.last().first()}".uppercase(Locale.US)
    }
    val single = parts.firstOrNull() ?: handle.trim().removePrefix("@").ifBlank { "K" }
    return single.take(2).uppercase(Locale.US)
}

private fun affiliateMonogram(orgName: String): String =
    orgName.trim().split(Regex("\\s+"))
        .mapNotNull { it.firstOrNull()?.toString() }
        .joinToString("")
        .take(2)
        .uppercase(Locale.US)
        .ifBlank { "KZ" }

@Composable
fun KruzProfileShareCardDialog(
    displayName: String,
    handle: String,
    userId: String = "",
    bio: String = "",
    campus: String = "",
    location: String = "",
    avatarUrl: String? = null,
    @DrawableRes avatarRes: Int? = null,
    isSquareAvatar: Boolean = false,
    verified: Boolean = false,
    isOrg: Boolean = false,
    isGov: Boolean = false,
    affiliatedOrg: String? = null,
    affiliatedOrgAvatarUrl: String? = null,
    initialFinish: KruzPassFinish = KruzPassFinish.FLAME,
    onFinishChange: ((KruzPassFinish) -> Unit)? = null,
    joinedDate: String = "",
    followersCount: Int = 0,
    followingCount: Int = 0,
    karmaCount: Int = 0,
    achievementsCount: Int = 0,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val palette = LocalKruzPalette.current
    val stageTheme = remember(palette) { palette.toPassStageTheme() }
    val scope = rememberCoroutineScope()
    var finish by remember(initialFinish) { mutableStateOf(initialFinish) }
    var viewMode by remember { mutableStateOf("card") }
    var isPlaying by remember { mutableStateOf(true) }
    var copied by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }
    var exportMenu by remember { mutableStateOf<String?>(null) }

    var previewAvatarBmp by remember(avatarUrl, avatarRes) { mutableStateOf<Bitmap?>(null) }
    var previewAffBmp by remember(affiliatedOrgAvatarUrl) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(avatarUrl, avatarRes) {
        previewAvatarBmp = withContext(Dispatchers.IO) { loadAvatarBitmapForPass(context, avatarUrl, avatarRes) }
    }
    LaunchedEffect(affiliatedOrgAvatarUrl) {
        previewAffBmp = withContext(Dispatchers.IO) {
            if (!affiliatedOrgAvatarUrl.isNullOrBlank()) loadRemoteBitmapForPass(affiliatedOrgAvatarUrl) else null
        }
    }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }

    val cleanHandle = handle.trim().removePrefix("@").ifBlank { "kruz" }
    val shareUrl = remember(cleanHandle) { KruzShareHelper.profileUrl(cleanHandle) }
    val qr = remember(shareUrl) { KruzQrEncoder.encode(shareUrl) }
    val passId = remember(userId, cleanHandle) {
        KruzQrEncoder.formatKruzPassId(userId.ifBlank { cleanHandle })
    }
    val barcode = remember(passId) { KruzBarcodeEncoder.encodeCode128B(passId) }

    // Strict org-only square profile frame rule
    val effectiveSquare = isOrg && isSquareAvatar
    val hasSeal = verified || isOrg || isGov
    val cleanAffOrg = affiliatedOrg?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    // Affiliate badge is strictly Premium or above (single badge icon max)
    val canShowAffiliate = hasSeal && cleanAffOrg != null

    val campusLabel = when {
        campus.isNotBlank() && !campus.equals("ALL", ignoreCase = true) -> campus.trim()
        location.isNotBlank() -> location.trim()
        else -> "Kruz"
    }
    val joinedLabel = if (joinedDate.isNotBlank()) "Joined $joinedDate" else "@$cleanHandle"
    val identityLabel = when {
        isGov -> "Campus & SUG Official"
        isOrg -> "Verified Organization"
        verified -> "Verified Member"
        else -> "Kruz Identity"
    }
    val safeDisplayName = displayName.trim().ifBlank { cleanHandle }.take(16)
    val initials = remember(safeDisplayName, cleanHandle) { computeInitials(safeDisplayName, cleanHandle) }
    val clusterLabel = if (achievementsCount > 0) compactPassCount(achievementsCount) else compactPassCount(followersCount)

    fun selectFinish(next: KruzPassFinish) {
        finish = next
        onFinishChange?.invoke(next)
    }

    fun makeDrawParams(avBmp: Bitmap?, afBmp: Bitmap?) = PassDrawParams(
        displayName = safeDisplayName,
        initials = initials,
        cleanHandle = cleanHandle,
        shareUrl = shareUrl,
        passId = passId,
        campusLabel = campusLabel,
        joinedLabel = joinedLabel,
        identityLabel = identityLabel,
        clusterLabel = clusterLabel,
        hasSeal = hasSeal,
        isOrg = isOrg,
        isGov = isGov,
        isSquareFrame = effectiveSquare,
        affiliatedOrg = if (canShowAffiliate) cleanAffOrg else null,
        followersCount = followersCount,
        followingCount = followingCount,
        karmaCount = karmaCount,
        finish = finish,
        stageTheme = stageTheme,
        qr = qr,
        barcode = barcode,
        avatarBitmap = avBmp,
        affiliateBitmap = afBmp,
    )

    fun exportPassPng(saveOnly: Boolean) {
        if (busy != null) return
        exportMenu = null
        busy = if (saveOnly) "save-png" else "share-png"
        scope.launch {
            try {
                val bmp = withContext(Dispatchers.IO) {
                    val av = previewAvatarBmp ?: loadAvatarBitmapForPass(context, avatarUrl, avatarRes)
                    val af = previewAffBmp ?: if (canShowAffiliate && !affiliatedOrgAvatarUrl.isNullOrBlank()) {
                        loadRemoteBitmapForPass(affiliatedOrgAvatarUrl)
                    } else null
                    renderKruzPassBitmap(makeDrawParams(av, af))
                }
                if (saveOnly) {
                    val savedOk = withContext(Dispatchers.IO) { savePassPngToGallery(context, cleanHandle, bmp) }
                    if (savedOk) {
                        bmp.recycle()
                        onToast("Kruz Pass saved to Pictures/Kruz")
                    } else {
                        val file = withContext(Dispatchers.IO) { writePassPngToCache(context, cleanHandle, bmp) }
                        bmp.recycle()
                        shareFileIntent(context, file, "image/png", "Save Kruz Pass", "$safeDisplayName (@$cleanHandle) · Kruz Pass", shareUrl)
                    }
                } else {
                    val file = withContext(Dispatchers.IO) { writePassPngToCache(context, cleanHandle, bmp) }
                    bmp.recycle()
                    shareFileIntent(context, file, "image/png", "Share Kruz Pass", "$safeDisplayName (@$cleanHandle) · Kruz Pass", if (bio.isNotBlank()) "${bio.trim()}\n$shareUrl" else shareUrl)
                }
            } catch (_: Throwable) {
                onToast("Could not export Kruz Pass image")
            } finally {
                busy = null
            }
        }
    }

    fun exportPassVideo(saveOnly: Boolean) {
        if (busy != null) return
        exportMenu = null
        busy = if (saveOnly) "save-video" else "share-video"
        onToast("Creating Kruz Pass video…")
        scope.launch {
            try {
                val mp4File = withContext(Dispatchers.IO) {
                    val av = previewAvatarBmp ?: loadAvatarBitmapForPass(context, avatarUrl, avatarRes)
                    val af = previewAffBmp ?: if (canShowAffiliate && !affiliatedOrgAvatarUrl.isNullOrBlank()) {
                        loadRemoteBitmapForPass(affiliatedOrgAvatarUrl)
                    } else null
                    renderKruzPassMp4File(context, cleanHandle, makeDrawParams(av, af))
                }
                if (mp4File == null) {
                    onToast("Could not create Kruz Pass video")
                    return@launch
                }
                if (saveOnly) {
                    val savedOk = withContext(Dispatchers.IO) { savePassVideoToGallery(context, cleanHandle, mp4File) }
                    if (savedOk) {
                        onToast("Kruz Pass video saved to Movies/Kruz")
                    } else {
                        shareFileIntent(context, mp4File, "video/mp4", "Save Kruz Pass Video", "$safeDisplayName (@$cleanHandle) · Kruz Pass", shareUrl)
                    }
                } else {
                    shareFileIntent(context, mp4File, "video/mp4", "Share Kruz Pass Video", "$safeDisplayName (@$cleanHandle) · Kruz Pass", shareUrl)
                }
            } catch (_: Throwable) {
                onToast("Could not export Kruz Pass video")
            } finally {
                busy = null
            }
        }
    }

    fun exportPassPdf(saveOnly: Boolean) {
        if (busy != null) return
        exportMenu = null
        busy = if (saveOnly) "save-pdf" else "share-pdf"
        scope.launch {
            try {
                val pdfBytes = withContext(Dispatchers.IO) {
                    val av = previewAvatarBmp ?: loadAvatarBitmapForPass(context, avatarUrl, avatarRes)
                    val af = previewAffBmp ?: if (canShowAffiliate && !affiliatedOrgAvatarUrl.isNullOrBlank()) {
                        loadRemoteBitmapForPass(affiliatedOrgAvatarUrl)
                    } else null
                    renderKruzPassPdfBytes(makeDrawParams(av, af))
                }
                if (saveOnly) {
                    val savedOk = withContext(Dispatchers.IO) { savePassPdfToDownloads(context, cleanHandle, pdfBytes) }
                    if (savedOk) {
                        onToast("Kruz Pass PDF saved to Downloads/Kruz")
                    } else {
                        val file = withContext(Dispatchers.IO) { writePassPdfToCache(context, cleanHandle, pdfBytes) }
                        shareFileIntent(context, file, "application/pdf", "Save Kruz Pass PDF", "$safeDisplayName (@$cleanHandle) · Kruz Pass PDF", shareUrl)
                    }
                } else {
                    val file = withContext(Dispatchers.IO) { writePassPdfToCache(context, cleanHandle, pdfBytes) }
                    shareFileIntent(context, file, "application/pdf", "Share Kruz Pass PDF", "$safeDisplayName (@$cleanHandle) · Kruz Pass PDF", shareUrl)
                }
            } catch (_: Throwable) {
                onToast("Could not export Kruz Pass PDF")
            } finally {
                busy = null
            }
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "kruz_pass_loop")
    val animPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = VIDEO_SECONDS * 1000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "kruz_pass_phase",
    )
    val effectivePhase = if (isPlaying) animPhase else 0f

    BackHandler(enabled = true) {
        if (exportMenu != null) exportMenu = null else onDismiss()
    }

    val view = LocalView.current
    val lightBars = !palette.isDark
    if (!view.isInEditMode) {
        DisposableEffect(view, lightBars) {
            val activity = view.context.findKruzActivity()
            val controller = activity?.let { WindowCompat.getInsetsController(it.window, view) }
            val prevLightStatus = controller?.isAppearanceLightStatusBars
            val prevLightNav = controller?.isAppearanceLightNavigationBars
            controller?.isAppearanceLightStatusBars = lightBars
            controller?.isAppearanceLightNavigationBars = lightBars
            onDispose {
                if (controller != null) {
                    if (prevLightStatus != null) controller.isAppearanceLightStatusBars = prevLightStatus
                    if (prevLightNav != null) controller.isAppearanceLightNavigationBars = prevLightNav
                }
            }
        }
        SideEffect {
            val activity = view.context.findKruzActivity()
            val controller = activity?.let { WindowCompat.getInsetsController(it.window, view) }
            controller?.isAppearanceLightStatusBars = lightBars
            controller?.isAppearanceLightNavigationBars = lightBars
        }
    }

    KruzOverlayContainer(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bgCanvas),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top studio bar: Close + Card/Video switch + Download shortcut
            Row(
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(palette.bgSubtle)
                        .border(1.dp, palette.borderHairline, CircleShape)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.XBold, contentDescription = "Close", tint = palette.inkPrimary, modifier = Modifier.size(16.dp))
                }

                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(palette.bgSubtle)
                        .border(1.dp, palette.borderHairline, CircleShape)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    listOf("card" to "Card", "video" to "Video").forEach { (id, label) ->
                        val selected = viewMode == id
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (selected) Color(0xFFFF4F04) else Color.Transparent)
                                .clickable { viewMode = id }
                                .padding(horizontal = 14.dp, vertical = 5.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                label,
                                color = if (selected) Color.White else palette.inkSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(palette.bgSubtle)
                        .border(1.dp, palette.borderHairline, CircleShape)
                        .clickable(enabled = busy == null) { exportMenu = "download" },
                    contentAlignment = Alignment.Center,
                ) {
                    PassDownloadGlyph(tint = palette.inkPrimary, modifier = Modifier.size(16.dp))
                }
            }

            // Vertically balanced main pass stage filling remaining viewport
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                val availWidth = maxWidth
                val availHeight = maxHeight
                if (viewMode == "card") {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Column(
                            modifier = Modifier
                                .widthIn(max = 420.dp)
                                .fillMaxWidth()
                                .heightIn(min = availHeight)
                                .padding(horizontal = 14.dp, vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            // Header wordmark
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PassKruzMarkBox(size = 20.dp, fill = Color(0xFFFF4F04), eyeFill = Color.White)
                                Spacer(modifier = Modifier.width(7.dp))
                                Text(
                                    text = "Kruz Pass",
                                    color = palette.inkPrimary,
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = (-0.4).sp,
                                    style = PassNoFontPadStyle,
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            // Full-width Hero Kruz Pass Ticket (exact 676:732 ticket ratio, aligned with top bar)
                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(676f / 732f),
                            ) {
                                val ticketW = maxWidth
                                val s = ticketW / 676f
                                val density = LocalDensity.current
                                fun passSp(px: Float): TextUnit = with(density) { (s * px).toSp() }

                                // Unified Clipped Card Shell (676x732, r=52)
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .shadow(
                                            elevation = if (palette.isDark) 16.dp else 10.dp,
                                            shape = RoundedCornerShape(s * 52f),
                                        )
                                        .clip(RoundedCornerShape(s * 52f))
                                        .then(
                                            if (!palette.isDark) {
                                                Modifier.border(1.dp, Color(0x1F0C0C0E), RoundedCornerShape(s * 52f))
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .background(finish.lowerBg),
                                ) {
                                    // Upper warm alabaster plate with dot grid
                                    Box(
                                        modifier = Modifier
                                            .size(width = s * 676f, height = s * 250f)
                                            .background(Color(0xFFF6F6F4)),
                                    ) {
                                        Canvas(modifier = Modifier.fillMaxSize()) {
                                            val step = 22f * size.width / 676f
                                            val r = 1.35f * size.width / 676f
                                            var gx = 18f * size.width / 676f
                                            while (gx < size.width) {
                                                var gy = 18f * size.width / 676f
                                                while (gy < size.height) {
                                                    drawCircle(Color(0x0E0C0C0E), radius = r, center = Offset(gx, gy))
                                                    gy += step
                                                }
                                                gx += step
                                            }
                                        }

                                        // Name + Verified seal + SINGLE Affiliate badge (Premium+ only)
                                        Row(
                                            modifier = Modifier
                                                .offset(x = s * 40f, y = s * 42f)
                                                .widthIn(max = s * 460f),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(s * 8f),
                                        ) {
                                            Text(
                                                text = safeDisplayName,
                                                color = Color(0xFF0C0C0E),
                                                fontSize = passSp(43f),
                                                lineHeight = passSp(48f),
                                                fontWeight = FontWeight.ExtraBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                style = PassNoFontPadStyle,
                                            )
                                            if (hasSeal) {
                                                VerifiedBadge(size = s * 32f, isOrg = isOrg, isGov = isGov)
                                            }
                                            if (canShowAffiliate && cleanAffOrg != null) {
                                                KruzAffiliateBadge(
                                                    orgName = cleanAffOrg,
                                                    avatarUrl = affiliatedOrgAvatarUrl,
                                                    size = s * 30f,
                                                )
                                            }
                                        }

                                        Text(
                                            text = joinedLabel,
                                            color = Color(0xFF5E5E66),
                                            fontSize = passSp(19f),
                                            lineHeight = passSp(22f),
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            softWrap = false,
                                            style = PassNoFontPadStyle,
                                            modifier = Modifier.offset(x = s * 40f, y = s * 98f),
                                        )

                                        // Top-right borderless finish-adaptive Kruz logo + campus stamp
                                        Column(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(end = s * 41f, top = s * 33f)
                                                .width(s * 66f),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            PassKruzMarkBox(size = s * 62f, fill = finish.logoFill, eyeFill = finish.logoEye)
                                            Spacer(modifier = Modifier.height(s * 6f))
                                            Text(
                                                text = campusLabel.take(10).uppercase(Locale.US),
                                                color = Color(0xFF5E5E66),
                                                fontSize = passSp(15f),
                                                lineHeight = passSp(17f),
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 1.sp,
                                                maxLines = 1,
                                                softWrap = false,
                                                style = PassNoFontPadStyle,
                                            )
                                        }

                                        // Unified white badge count pill inside upper plate
                                        Row(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(end = s * 40f, bottom = s * 22f)
                                                .height(s * 40f)
                                                .clip(CircleShape)
                                                .background(Color.White)
                                                .border(s * 1.5f, Color(0x1A0C0C0E), CircleShape)
                                                .padding(start = s * 6f, end = s * 14f),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(s * 9f),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(s * 28f)
                                                    .clip(CircleShape)
                                                    .background(Color(0xFF0C0C0E)),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                PassKruzMarkBox(size = s * 14f, fill = Color(0xFFFF4F04), eyeFill = Color.White)
                                            }
                                            Text(
                                                text = clusterLabel,
                                                color = Color(0xFF0C0C0E),
                                                fontSize = passSp(18f),
                                                lineHeight = passSp(20f),
                                                fontWeight = FontWeight.ExtraBold,
                                                maxLines = 1,
                                                softWrap = false,
                                                style = PassNoFontPadStyle,
                                            )
                                        }
                                    }

                                    // Lower solid matte accent plate
                                    Box(
                                        modifier = Modifier
                                            .offset(y = s * 250f)
                                            .size(width = s * 676f, height = s * 482f)
                                            .background(finish.lowerBg),
                                    ) {
                                        // Dashed ticket perforation seam
                                        Canvas(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = s * 26f)
                                                .height(s * 2f),
                                        ) {
                                            val dash = 8f * size.width / 624f
                                            drawLine(
                                                color = finish.seamDash,
                                                start = Offset(0f, 1f),
                                                end = Offset(size.width, 1f),
                                                strokeWidth = 2f * size.width / 624f,
                                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash), 0f),
                                            )
                                        }

                                        // Header labels (no bullet dot)
                                        Column(modifier = Modifier.offset(x = s * 40f, y = s * 108f)) {
                                            Text(
                                                text = identityLabel.uppercase(Locale.US),
                                                color = finish.muted,
                                                fontSize = passSp(15f),
                                                lineHeight = passSp(18f),
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 0.6.sp,
                                                maxLines = 1,
                                                softWrap = false,
                                                style = PassNoFontPadStyle,
                                            )
                                            Text(
                                                text = "Profile Pass",
                                                color = finish.ink,
                                                fontSize = passSp(35f),
                                                lineHeight = passSp(40f),
                                                fontWeight = FontWeight.ExtraBold,
                                                maxLines = 1,
                                                softWrap = false,
                                                style = PassNoFontPadStyle,
                                            )
                                        }

                                        // Interactive Copy / Share / Download buttons
                                        Row(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(end = s * 40f, top = s * 110f),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(s * 12f),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(s * 52f)
                                                    .clip(CircleShape)
                                                    .border(s * 2f, finish.outline, CircleShape)
                                                    .clickable {
                                                        KruzShareHelper.copyToClipboard(context, "Kruz profile link", shareUrl)
                                                        copied = true
                                                        onToast("Profile link copied")
                                                    },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                if (copied) {
                                                    Icon(KruzIcons.CheckBold, contentDescription = "Copied", tint = finish.ink, modifier = Modifier.size(s * 22f))
                                                } else {
                                                    PassLinkGlyph(tint = finish.ink, modifier = Modifier.size(s * 22f))
                                                }
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .size(s * 58f)
                                                    .clip(CircleShape)
                                                    .background(finish.primaryBtnBg)
                                                    .clickable(enabled = busy == null) { exportMenu = "share" },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                PassShareUpGlyph(tint = finish.primaryBtnInk, modifier = Modifier.size(s * 24f))
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .size(s * 52f)
                                                    .clip(CircleShape)
                                                    .border(s * 2f, finish.outline, CircleShape)
                                                    .clickable(enabled = busy == null) { exportMenu = "download" },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                PassDownloadGlyph(tint = finish.ink, modifier = Modifier.size(s * 22f))
                                            }
                                        }

                                        // Corner-bracketed QR code
                                        Box(
                                            modifier = Modifier
                                                .offset(x = s * 40f, y = s * 190f)
                                                .size(s * 216f),
                                        ) {
                                            Canvas(modifier = Modifier.fillMaxSize()) {
                                                val sc = size.width / 216f
                                                val bLen = 18f * sc
                                                val sw = 3f * sc
                                                val c = finish.muted
                                                drawLine(c, Offset(0f, bLen), Offset(0f, 0f), sw)
                                                drawLine(c, Offset(0f, 0f), Offset(bLen, 0f), sw)
                                                drawLine(c, Offset(size.width - bLen, 0f), Offset(size.width, 0f), sw)
                                                drawLine(c, Offset(size.width, 0f), Offset(size.width, bLen), sw)
                                                drawLine(c, Offset(0f, size.height - bLen), Offset(0f, size.height), sw)
                                                drawLine(c, Offset(0f, size.height), Offset(bLen, size.height), sw)
                                                drawLine(c, Offset(size.width - bLen, size.height), Offset(size.width, size.height), sw)
                                                drawLine(c, Offset(size.width, size.height), Offset(size.width, size.height - bLen), sw)

                                                val pad = 14f * sc
                                                val inner = size.width - pad * 2f
                                                val mod = inner / qr.size.toFloat()
                                                for (r in 0 until qr.size) {
                                                    val row = qr.modules[r]
                                                    for (col in 0 until qr.size) {
                                                        if (row[col]) {
                                                            drawRect(
                                                                color = finish.qrColor,
                                                                topLeft = Offset(pad + col * mod, pad + r * mod),
                                                                size = androidx.compose.ui.geometry.Size(mod + 0.5f, mod + 0.5f),
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        // 3-row hairline-divided spec stack
                                        Column(
                                            modifier = Modifier
                                                .offset(x = s * 290f, y = s * 198f)
                                                .width(s * 346f),
                                        ) {
                                            PassSpecRow(
                                                label = "USERNAME",
                                                value = "@$cleanHandle",
                                                finish = finish,
                                                labelFontSize = passSp(15f),
                                                valueFontSize = passSp(24f),
                                                labelLineHeight = passSp(18f),
                                                valueLineHeight = passSp(27f),
                                                showDivider = true,
                                                s = s,
                                            )
                                            PassSpecRow(
                                                label = "CAMPUS",
                                                value = campusLabel,
                                                finish = finish,
                                                labelFontSize = passSp(15f),
                                                valueFontSize = passSp(24f),
                                                labelLineHeight = passSp(18f),
                                                valueLineHeight = passSp(27f),
                                                showDivider = true,
                                                s = s,
                                            )
                                            PassSpecRow(
                                                label = "KRUZ ID",
                                                value = passId,
                                                finish = finish,
                                                labelFontSize = passSp(15f),
                                                valueFontSize = passSp(24f),
                                                labelLineHeight = passSp(18f),
                                                valueLineHeight = passSp(27f),
                                                showDivider = false,
                                                s = s,
                                            )
                                        }

                                        // Footer bar: plain affiliation text (no duplicate icon) + borderless real Code 128B barcode
                                        Box(
                                            modifier = Modifier
                                                .offset(x = s * 40f, y = s * 424f)
                                                .size(width = s * 596f, height = s * 58f),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(s * 1.5f)
                                                    .background(finish.divider),
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxSize(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                if (canShowAffiliate && cleanAffOrg != null) {
                                                    Text(
                                                        text = buildAnnotatedString {
                                                            withStyle(SpanStyle(color = finish.muted, fontWeight = FontWeight.SemiBold)) {
                                                                append("Affiliated with ")
                                                            }
                                                            withStyle(SpanStyle(color = finish.ink, fontWeight = FontWeight.ExtraBold)) {
                                                                append(cleanAffOrg)
                                                            }
                                                        },
                                                        fontSize = passSp(17f),
                                                        lineHeight = passSp(20f),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        style = PassNoFontPadStyle,
                                                        modifier = Modifier.weight(1f).padding(end = s * 12f),
                                                    )
                                                } else {
                                                    Text(
                                                        text = "KRUZ PASS · EST. 2026",
                                                        color = finish.muted,
                                                        fontSize = passSp(13.5f),
                                                        lineHeight = passSp(16f),
                                                        fontWeight = FontWeight.ExtraBold,
                                                        letterSpacing = 1.6.sp,
                                                        maxLines = 1,
                                                        softWrap = false,
                                                        style = PassNoFontPadStyle,
                                                    )
                                                }

                                                Canvas(modifier = Modifier.size(width = s * 226f, height = s * 24f)) {
                                                    val modW = size.width / barcode.totalModules.toFloat()
                                                    for (bar in barcode.bars) {
                                                        drawRect(
                                                            color = finish.qrColor,
                                                            topLeft = Offset(bar.x * modW, 0f),
                                                            size = androidx.compose.ui.geometry.Size(bar.width * modW, size.height),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    // Semicircular punch notches (r=12)
                                    Box(
                                        modifier = Modifier
                                            .offset(x = -(s * 12f), y = s * 238f)
                                            .size(s * 24f)
                                            .clip(CircleShape)
                                            .background(palette.bgCanvas)
                                            .then(
                                                if (!palette.isDark) {
                                                    Modifier.border(1.dp, Color(0x1F0C0C0E), CircleShape)
                                                } else {
                                                    Modifier
                                                },
                                            ),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .offset(x = s * 12f, y = s * 238f)
                                            .size(s * 24f)
                                            .clip(CircleShape)
                                            .background(palette.bgCanvas)
                                            .then(
                                                if (!palette.isDark) {
                                                    Modifier.border(1.dp, Color(0x1F0C0C0E), CircleShape)
                                                } else {
                                                    Modifier
                                                },
                                            ),
                                    )
                                }

                                // Elevated Portrait resting across seam
                                val outerShape = if (effectiveSquare) RoundedCornerShape(s * 49f) else CircleShape
                                val innerShape = if (effectiveSquare) RoundedCornerShape(s * 42f) else CircleShape
                                Box(
                                    modifier = Modifier
                                        .offset(x = s * 243f, y = s * 151f)
                                        .size(s * 190f)
                                        .shadow(elevation = 10.dp, shape = outerShape)
                                        .clip(outerShape)
                                        .background(Color(0xFFF6F6F4))
                                        .padding(s * 7f),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(innerShape)
                                            .background(Color(0xFF16161B)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (!avatarUrl.isNullOrBlank() || avatarRes != null) {
                                            KruzMediaImage(
                                                resId = avatarRes,
                                                url = avatarUrl,
                                                contentDescription = safeDisplayName,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        } else {
                                            Text(
                                                text = initials,
                                                color = Color(0xFFF6F6F4),
                                                fontSize = passSp(64f),
                                                lineHeight = passSp(68f),
                                                fontWeight = FontWeight.ExtraBold,
                                                style = PassNoFontPadStyle,
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(18.dp))

                            // Native responsive Profile Snapshot strip + finish selector dots (zero text clipping)
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "Profile Snapshot",
                                        color = palette.inkSecondary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        style = PassNoFontPadStyle,
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        KruzPassFinish.entries.forEach { item ->
                                            val sel = item == finish
                                            Box(
                                                modifier = Modifier
                                                    .size(22.dp)
                                                    .clip(CircleShape)
                                                    .background(item.swatch)
                                                    .border(
                                                        width = if (sel) 2.5.dp else 1.5.dp,
                                                        color = if (sel) palette.inkPrimary else palette.borderStrong,
                                                        shape = CircleShape,
                                                    )
                                                    .clickable { selectFinish(item) },
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    listOf(
                                        compactPassCount(followersCount) to "Followers",
                                        compactPassCount(followingCount) to "Following",
                                        compactPassCount(karmaCount) to "Karma",
                                    ).forEachIndexed { idx, (num, lbl) ->
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 74.dp)
                                                .clip(RoundedCornerShape(16.dp))
                                                .background(if (idx == 0 && palette.isDark) palette.bgCard else palette.bgSubtle)
                                                .border(1.dp, palette.borderHairline, RoundedCornerShape(16.dp))
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text(
                                                text = num,
                                                color = palette.inkPrimary,
                                                fontSize = 21.sp,
                                                lineHeight = 24.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                maxLines = 1,
                                                softWrap = false,
                                                style = PassNoFontPadStyle,
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = lbl,
                                                color = palette.inkSecondary,
                                                fontSize = 12.sp,
                                                lineHeight = 15.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis,
                                                style = PassNoFontPadStyle,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Live seamless 5-second video preview (exact same renderer as MP4 export!)
                    val maxStageH = (availHeight - 68.dp).coerceAtLeast(180.dp)
                    val stageWFromH = maxStageH * (STAGE_W / STAGE_H)
                    val videoW = minOf((availWidth - 28.dp).coerceAtLeast(180.dp), stageWFromH, 420.dp)
                    val params = remember(
                        finish, stageTheme, safeDisplayName, cleanHandle, shareUrl, passId, campusLabel,
                        joinedLabel, identityLabel, clusterLabel, hasSeal, isOrg, isGov,
                        effectiveSquare, cleanAffOrg, followersCount, followingCount, karmaCount,
                        previewAvatarBmp, previewAffBmp,
                    ) {
                        makeDrawParams(previewAvatarBmp, previewAffBmp)
                    }
                    Column(
                        modifier = Modifier.width(videoW).verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(STAGE_W / STAGE_H)
                                .clip(RoundedCornerShape(22.dp))
                                .border(1.dp, palette.borderHairline, RoundedCornerShape(22.dp))
                                .background(palette.bgCanvas),
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val nc = drawContext.canvas.nativeCanvas
                                nc.save()
                                nc.scale(size.width / STAGE_W, size.height / STAGE_H)
                                drawKruzPassFrame(nc, params, effectivePhase, animated = true)
                                nc.restore()
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CircleShape)
                                .background(palette.bgSubtle)
                                .border(1.dp, palette.borderHairline, CircleShape)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFFF4F04))
                                    .clickable { isPlaying = !isPlaying },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = if (isPlaying) "❚❚" else "▶",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(5.dp)
                                    .clip(CircleShape)
                                    .background(palette.borderStrong),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(effectivePhase.coerceIn(0f, 1f))
                                        .height(5.dp)
                                        .background(Color(0xFFFF4F04)),
                                )
                            }
                            Text(
                                text = "0:0${(effectivePhase * VIDEO_SECONDS).toInt().coerceIn(0, 4)}",
                                color = palette.inkSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            // Quiet footer URL anchored cleanly above navigation bar in Card mode
            if (viewMode == "card") {
                Text(
                    text = shareUrl.removePrefix("https://").removePrefix("http://"),
                    color = palette.inkMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = PassNoFontPadStyle,
                    modifier = Modifier
                        .widthIn(max = 420.dp)
                        .fillMaxWidth()
                        .clickable {
                            KruzShareHelper.copyToClipboard(context, "Kruz profile link", shareUrl)
                            copied = true
                            onToast("Profile link copied")
                        }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }

        // Export Option Sheet (no resolution or format specs mentioned)
        if (exportMenu != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (palette.isDark) Color(0x9E000000) else Color(0x73000000))
                    .clickable { exportMenu = null },
                contentAlignment = Alignment.BottomCenter,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 400.dp)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 22.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(palette.sheetBg)
                        .border(1.dp, palette.borderHairline, RoundedCornerShape(22.dp))
                        .clickable(enabled = false) {}
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (exportMenu == "download") "Download Kruz Pass" else "Share Kruz Pass",
                            color = palette.inkPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(palette.bgCard)
                                .clickable { exportMenu = null },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(KruzIcons.XBold, contentDescription = "Close", tint = palette.inkPrimary, modifier = Modifier.size(13.dp))
                        }
                    }

                    if (exportMenu == "download") {
                        PassExportRow("Image (PNG)", "Save pass as image", accent = true, glyph = { t, m -> PassImageGlyph(t, m) }) { exportPassPng(saveOnly = true) }
                        PassExportRow("Video", "Animated motion pass", accent = false, glyph = { t, m -> PassVideoGlyph(t, m) }) { exportPassVideo(saveOnly = true) }
                        PassExportRow("PDF Document", "Print & share-ready PDF", accent = false, glyph = { t, m -> PassPdfGlyph(t, m) }) { exportPassPdf(saveOnly = true) }
                    } else {
                        PassExportRow("Share as Image (PNG)", "Best for socials & chats", accent = true, glyph = { t, m -> PassImageGlyph(t, m) }) { exportPassPng(saveOnly = false) }
                        PassExportRow("Share as Video", "Smooth looping card video", accent = false, glyph = { t, m -> PassVideoGlyph(t, m) }) { exportPassVideo(saveOnly = false) }
                        PassExportRow("Share as PDF", "Send as printable document", accent = false, glyph = { t, m -> PassPdfGlyph(t, m) }) { exportPassPdf(saveOnly = false) }
                        PassExportRow("Share Profile Link", shareUrl.removePrefix("https://").removePrefix("http://"), accent = false, glyph = { t, m -> PassLinkGlyph(t, m) }) {
                            exportMenu = null
                            KruzShareHelper.shareLink(context, "$safeDisplayName (@$cleanHandle) on Kruz", bio, shareUrl)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PassSpecRow(
    label: String,
    value: String,
    finish: KruzPassFinish,
    labelFontSize: TextUnit,
    valueFontSize: TextUnit,
    labelLineHeight: TextUnit,
    valueLineHeight: TextUnit,
    showDivider: Boolean,
    s: androidx.compose.ui.unit.Dp,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(s * 70f)
            .padding(top = s * 8f),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            Text(
                text = label,
                color = finish.muted,
                fontSize = labelFontSize,
                lineHeight = labelLineHeight,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                style = PassNoFontPadStyle,
            )
            Spacer(modifier = Modifier.height(s * 2f))
            Text(
                text = value,
                color = finish.ink,
                fontSize = valueFontSize,
                lineHeight = valueLineHeight,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                style = PassNoFontPadStyle,
            )
        }
        if (showDivider) {
            Box(modifier = Modifier.fillMaxWidth().height(s * 1.5f).background(finish.divider))
        }
    }
}

@Composable
private fun PassExportRow(
    title: String,
    subtitle: String,
    accent: Boolean,
    glyph: @Composable (Color, Modifier) -> Unit,
    onClick: () -> Unit,
) {
    val palette = LocalKruzPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (palette.isDark) palette.bgCard else palette.bgCanvas)
            .border(1.dp, palette.borderHairline, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(
                    when {
                        accent -> Color(0x24FF4F04)
                        palette.isDark -> Color(0x14FFFFFF)
                        else -> palette.bgCard
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            glyph(if (accent) Color(0xFFFF4F04) else palette.inkPrimary, Modifier.size(18.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = palette.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = palette.inkSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun PassKruzMarkBox(size: androidx.compose.ui.unit.Dp, fill: Color, eyeFill: Color) {
    Canvas(modifier = Modifier.size(size)) {
        val sx = this.size.width / 100f
        val sy = this.size.height / 100f
        scale(scaleX = sx, scaleY = sy, pivot = Offset.Zero) {
            val tri = Path().apply {
                moveTo(44.8f, 18.8f)
                quadraticTo(50f, 10f, 55.2f, 18.8f)
                lineTo(89.2f, 78.6f)
                quadraticTo(94.2f, 87.3f, 84.2f, 87.3f)
                lineTo(15.8f, 87.3f)
                quadraticTo(5.8f, 87.3f, 10.8f, 78.6f)
                close()
            }
            drawPath(tri, color = fill)
            rotate(degrees = 23f, pivot = Offset(42.2f, 43.2f)) {
                drawRoundRect(
                    color = eyeFill,
                    topLeft = Offset(39.4f, 36.8f),
                    size = androidx.compose.ui.geometry.Size(5.6f, 12.8f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.8f, 2.8f),
                )
            }
            rotate(degrees = -23f, pivot = Offset(57.8f, 43.2f)) {
                drawRoundRect(
                    color = eyeFill,
                    topLeft = Offset(55.0f, 36.8f),
                    size = androidx.compose.ui.geometry.Size(5.6f, 12.8f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.8f, 2.8f),
                )
            }
        }
    }
}

@Composable
private fun PassLinkGlyph(tint: Color, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val sw = size.minDimension * 0.11f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val p1 = Path().apply {
            moveTo(size.width * 0.42f, size.height * 0.56f)
            lineTo(size.width * 0.72f, size.height * 0.26f)
        }
        drawPath(p1, color = tint, style = stroke)
        drawCircle(tint, radius = size.minDimension * 0.20f, center = Offset(size.width * 0.34f, size.height * 0.64f), style = stroke)
        drawCircle(tint, radius = size.minDimension * 0.20f, center = Offset(size.width * 0.66f, size.height * 0.36f), style = stroke)
    }
}

@Composable
private fun PassShareUpGlyph(tint: Color, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.105f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawLine(tint, Offset(w * 0.5f, h * 0.14f), Offset(w * 0.5f, h * 0.62f), sw, cap = StrokeCap.Round)
        val arrow = Path().apply {
            moveTo(w * 0.30f, h * 0.33f)
            lineTo(w * 0.50f, h * 0.13f)
            lineTo(w * 0.70f, h * 0.33f)
        }
        drawPath(arrow, color = tint, style = stroke)
        val tray = Path().apply {
            moveTo(w * 0.20f, h * 0.56f)
            lineTo(w * 0.20f, h * 0.78f)
            quadraticTo(w * 0.20f, h * 0.86f, w * 0.28f, h * 0.86f)
            lineTo(w * 0.72f, h * 0.86f)
            quadraticTo(w * 0.80f, h * 0.86f, w * 0.80f, h * 0.78f)
            lineTo(w * 0.80f, h * 0.56f)
        }
        drawPath(tray, color = tint, style = stroke)
    }
}

@Composable
private fun PassDownloadGlyph(tint: Color, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.105f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawLine(tint, Offset(w * 0.5f, h * 0.16f), Offset(w * 0.5f, h * 0.64f), sw, cap = StrokeCap.Round)
        val arrow = Path().apply {
            moveTo(w * 0.30f, h * 0.45f)
            lineTo(w * 0.50f, h * 0.65f)
            lineTo(w * 0.70f, h * 0.45f)
        }
        drawPath(arrow, color = tint, style = stroke)
        drawLine(tint, Offset(w * 0.22f, h * 0.84f), Offset(w * 0.78f, h * 0.84f), sw, cap = StrokeCap.Round)
    }
}

@Composable
private fun PassImageGlyph(tint: Color, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.10f
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.14f, h * 0.18f),
            size = androidx.compose.ui.geometry.Size(w * 0.72f, h * 0.64f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.12f, w * 0.12f),
            style = Stroke(width = sw),
        )
        drawCircle(tint, radius = w * 0.075f, center = Offset(w * 0.36f, h * 0.40f))
        val ridge = Path().apply {
            moveTo(w * 0.16f, h * 0.76f)
            lineTo(w * 0.44f, h * 0.52f)
            lineTo(w * 0.60f, h * 0.66f)
            lineTo(w * 0.74f, h * 0.54f)
            lineTo(w * 0.86f, h * 0.70f)
        }
        drawPath(ridge, color = tint, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun PassVideoGlyph(tint: Color, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.10f
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.10f, h * 0.22f),
            size = androidx.compose.ui.geometry.Size(w * 0.58f, h * 0.56f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.12f, w * 0.12f),
            style = Stroke(width = sw),
        )
        val lens = Path().apply {
            moveTo(w * 0.68f, h * 0.42f)
            lineTo(w * 0.90f, h * 0.28f)
            lineTo(w * 0.90f, h * 0.72f)
            lineTo(w * 0.68f, h * 0.58f)
            close()
        }
        drawPath(lens, color = tint, style = Stroke(width = sw, join = StrokeJoin.Round))
    }
}

@Composable
private fun PassPdfGlyph(tint: Color, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.10f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val doc = Path().apply {
            moveTo(w * 0.22f, h * 0.12f)
            lineTo(w * 0.60f, h * 0.12f)
            lineTo(w * 0.80f, h * 0.32f)
            lineTo(w * 0.80f, h * 0.88f)
            lineTo(w * 0.22f, h * 0.88f)
            close()
        }
        drawPath(doc, color = tint, style = stroke)
        val fold = Path().apply {
            moveTo(w * 0.60f, h * 0.12f)
            lineTo(w * 0.60f, h * 0.32f)
            lineTo(w * 0.80f, h * 0.32f)
        }
        drawPath(fold, color = tint, style = stroke)
        drawLine(tint, Offset(w * 0.34f, h * 0.54f), Offset(w * 0.68f, h * 0.54f), sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.34f, h * 0.70f), Offset(w * 0.58f, h * 0.70f), sw, cap = StrokeCap.Round)
    }
}

private data class PassStageTheme(
    val isDark: Boolean,
    val backdropHex: Int,
    val headerInkHex: Int,
    val snapLabelHex: Int,
    val tilePrimaryBgHex: Int,
    val tileSecondaryBgHex: Int,
    val tileBorderHex: Int,
    val tileValueHex: Int,
    val tileLabelHex: Int,
    val footerUrlHex: Int,
    val cardBorderHex: Int,
)

private fun KruzPalette.toPassStageTheme(): PassStageTheme = PassStageTheme(
    isDark = isDark,
    backdropHex = bgCanvas.toArgb(),
    headerInkHex = inkPrimary.toArgb(),
    snapLabelHex = inkSecondary.toArgb(),
    tilePrimaryBgHex = (if (isDark) bgCard else bgSubtle).toArgb(),
    tileSecondaryBgHex = bgSubtle.toArgb(),
    tileBorderHex = borderHairline.toArgb(),
    tileValueHex = inkPrimary.toArgb(),
    tileLabelHex = inkSecondary.toArgb(),
    footerUrlHex = inkMuted.toArgb(),
    cardBorderHex = if (isDark) 0x00000000 else 0x1F0C0C0E,
)

private data class PassDrawParams(
    val displayName: String,
    val initials: String,
    val cleanHandle: String,
    val shareUrl: String,
    val passId: String,
    val campusLabel: String,
    val joinedLabel: String,
    val identityLabel: String,
    val clusterLabel: String,
    val hasSeal: Boolean,
    val isOrg: Boolean,
    val isGov: Boolean,
    val isSquareFrame: Boolean,
    val affiliatedOrg: String?,
    val followersCount: Int,
    val followingCount: Int,
    val karmaCount: Int,
    val finish: KruzPassFinish,
    val stageTheme: PassStageTheme,
    val qr: KruzQrEncoder.QrMatrix,
    val barcode: KruzBarcodeEncoder.EncodedBarcode,
    val avatarBitmap: Bitmap?,
    val affiliateBitmap: Bitmap?,
)

private val sealPathCache: AndroidPath by lazy { PathParser.createPathFromPathData(EXES_SEAL_PATH_DATA) ?: AndroidPath() }
private val checkPathCache: AndroidPath by lazy { PathParser.createPathFromPathData(EXES_CHECK_PATH_DATA) ?: AndroidPath() }
private val glintPathCache: AndroidPath by lazy { PathParser.createPathFromPathData(GLINT_PATH_DATA) ?: AndroidPath() }

private fun drawVerifiedSealAndroidCanvas(
    c: AndroidCanvas,
    x: Float,
    y: Float,
    size: Float,
    isOrg: Boolean,
    isGov: Boolean,
    phase: Float,
    animated: Boolean,
) {
    val s = size / 22f
    val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.DITHER_FLAG)
    c.save()
    c.translate(x, y)
    c.scale(s, s)

    when {
        isOrg -> {
            p.shader = LinearGradient(
                2.5f, 2f, 19.5f, 20f,
                intArrayOf(
                    AndroidColor.parseColor("#FFD1B3"),
                    AndroidColor.parseColor("#FF7A45"),
                    AndroidColor.parseColor("#FF4F04"),
                    AndroidColor.parseColor("#C93300"),
                ),
                floatArrayOf(0f, 0.30f, 0.68f, 1f),
                Shader.TileMode.CLAMP,
            )
            c.drawPath(sealPathCache, p)
            p.shader = null

            c.save()
            c.clipPath(sealPathCache)
            p.shader = LinearGradient(
                4f, 1.5f, 17f, 16f,
                intArrayOf(0x9EFFFFFF.toInt(), 0x2EFFE1CE, 0x00FFFFFF, 0x47FFC7A6),
                floatArrayOf(0f, 0.40f, 0.68f, 1f),
                Shader.TileMode.CLAMP,
            )
            val sheenTri = AndroidPath().apply { moveTo(0f, 0f); lineTo(13f, 0f); lineTo(3f, 15f); lineTo(0f, 15f); close() }
            c.drawPath(sheenTri, p)
            p.shader = null

            p.color = 0x38FFFFFF
            val band = AndroidPath().apply { moveTo(15f, 0f); lineTo(20f, 0f); lineTo(8f, 22f); lineTo(3f, 22f); close() }
            c.drawPath(band, p)

            val cycle = if (animated) ((phase * VIDEO_SECONDS / 1.9f) % 1f) else 0.48f
            val shift = cycle * 38f
            c.save()
            c.translate(shift, 0f)
            p.shader = LinearGradient(
                -17f, 0f, -1f, 7f,
                intArrayOf(0x00FFFFFF, 0x47FFFFFF, 0xF5FFFFFF.toInt(), 0x61FFE1CE, 0x00FFFFFF),
                floatArrayOf(0f, 0.38f, 0.50f, 0.62f, 1f),
                Shader.TileMode.CLAMP,
            )
            val flash = AndroidPath().apply { moveTo(-8f, 0f); lineTo(-1f, 0f); lineTo(-10f, 22f); lineTo(-17f, 22f); close() }
            c.drawPath(flash, p)
            p.shader = null
            c.restore()

            val glintAlpha = if (animated) {
                if (cycle < 0.5f) 0.18f + cycle * 2f * 0.82f else 1f - (cycle - 0.5f) * 2f * 0.82f
            } else 0.92f
            p.color = AndroidColor.argb((glintAlpha * 255).toInt().coerceIn(0, 255), 255, 255, 255)
            c.drawPath(glintPathCache, p)
            c.restore()
        }
        isGov -> {
            p.shader = LinearGradient(
                0f, 0f, 22f, 22f,
                intArrayOf(
                    AndroidColor.parseColor("#E89A72"),
                    AndroidColor.parseColor("#9E8278"),
                    AndroidColor.parseColor("#6B7280"),
                ),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP,
            )
            c.drawPath(sealPathCache, p)
            p.shader = null
            c.save()
            c.clipPath(sealPathCache)
            p.color = 0x24FFFFFF
            val sheen = AndroidPath().apply { moveTo(0f, 0f); lineTo(12f, 0f); lineTo(2f, 16f); lineTo(0f, 16f); close() }
            c.drawPath(sheen, p)
            c.restore()
        }
        else -> {
            p.color = AndroidColor.parseColor("#FF4F04")
            c.drawPath(sealPathCache, p)
        }
    }

    p.color = AndroidColor.WHITE
    c.drawPath(checkPathCache, p)
    c.restore()
}

private fun drawAffiliateBadgeAndroidCanvas(
    c: AndroidCanvas,
    x: Float,
    y: Float,
    size: Float,
    orgName: String,
    bitmap: Bitmap?,
) {
    val r = maxOf(4f, size * 0.24f)
    val rect = RectF(x, y, x + size, y + size)
    val clip = AndroidPath().apply { addRoundRect(rect, r, r, AndroidPath.Direction.CW) }
    val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.DITHER_FLAG)
    c.save()
    c.clipPath(clip)
    if (bitmap != null) {
        val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val sc = maxOf(size / bitmap.width.toFloat(), size / bitmap.height.toFloat())
        val mat = Matrix().apply {
            setScale(sc, sc)
            postTranslate(x + (size - bitmap.width * sc) / 2f, y + (size - bitmap.height * sc) / 2f)
        }
        shader.setLocalMatrix(mat)
        p.shader = shader
        c.drawRect(rect, p)
        p.shader = null
    } else {
        p.color = AndroidColor.parseColor("#22252E")
        c.drawRect(rect, p)
        p.color = AndroidColor.parseColor("#F4F5F7")
        p.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        p.textSize = size * 0.44f
        p.textAlign = Paint.Align.CENTER
        val fm = p.fontMetrics
        c.drawText(affiliateMonogram(orgName), rect.centerX(), rect.centerY() - (fm.ascent + fm.descent) / 2f, p)
    }
    c.restore()

    p.style = Paint.Style.STROKE
    p.strokeWidth = maxOf(1f, size * 0.04f)
    p.color = 0x330C0C0E
    c.drawRoundRect(rect, r, r, p)
}

private fun drawKruzMarkAndroidCanvas(
    c: AndroidCanvas,
    left: Float,
    top: Float,
    size: Float,
    fillHex: Int,
    eyeHex: Int,
) {
    val s = size / 100f
    val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG).apply { style = Paint.Style.FILL }
    c.save()
    c.translate(left, top)
    c.scale(s, s)
    p.color = fillHex
    val tri = AndroidPath().apply {
        moveTo(44.8f, 18.8f)
        quadTo(50f, 10f, 55.2f, 18.8f)
        lineTo(89.2f, 78.6f)
        quadTo(94.2f, 87.3f, 84.2f, 87.3f)
        lineTo(15.8f, 87.3f)
        quadTo(5.8f, 87.3f, 10.8f, 78.6f)
        close()
    }
    c.drawPath(tri, p)
    p.color = eyeHex
    c.save()
    c.translate(42.2f, 43.2f)
    c.rotate(23f)
    c.drawRoundRect(RectF(-2.8f, -6.4f, 2.8f, 6.4f), 2.8f, 2.8f, p)
    c.restore()
    c.save()
    c.translate(57.8f, 43.2f)
    c.rotate(-23f)
    c.drawRoundRect(RectF(-2.8f, -6.4f, 2.8f, 6.4f), 2.8f, 2.8f, p)
    c.restore()
    c.restore()
}

private fun drawKruzPassFrame(
    c: AndroidCanvas,
    params: PassDrawParams,
    phase: Float,
    animated: Boolean,
) {
    val f = params.finish
    val t = params.stageTheme
    val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.DITHER_FLAG)
    val bold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    val regular = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)

    // 1. Theme-adaptive stage backdrop
    c.drawColor(t.backdropHex)

    // 2. Top wordmark
    drawKruzMarkAndroidCanvas(c, STAGE_W / 2f - 84f, 38f, 28f, AndroidColor.parseColor("#FF4F04"), AndroidColor.WHITE)
    p.typeface = bold
    p.textSize = 28f
    p.color = t.headerInkHex
    val headerFm = p.fontMetrics
    c.drawText("Kruz Pass", STAGE_W / 2f - 46f, 52f - (headerFm.ascent + headerFm.descent) / 2f, p)

    // 3. Unified Card Shell geometry (52, 92, 676x732, r=52)
    val cardX = 52f
    val cardW = STAGE_W - cardX * 2f
    val cardY = 92f
    val upperH = 250f
    val lowerY = cardY + upperH
    val lowerH = 482f
    val cardH = upperH + lowerH
    val cardR = 52f
    val cardRect = RectF(cardX, cardY, cardX + cardW, cardY + cardH)
    val shellPath = AndroidPath().apply { addRoundRect(cardRect, cardR, cardR, AndroidPath.Direction.CW) }

    c.save()
    c.clipPath(shellPath)

    // Solid matte plates
    p.style = Paint.Style.FILL
    p.color = AndroidColor.parseColor("#F6F6F4")
    c.drawRect(cardX, cardY, cardX + cardW, lowerY, p)
    p.color = f.lowerBgHex
    c.drawRect(cardX, lowerY, cardX + cardW, cardY + cardH, p)

    // Continuous rotated-axis pure-white specular sweep (video mode only)
    if (animated) {
        c.save()
        c.translate(cardX + cardW / 2f, cardY + cardH / 2f)
        c.rotate(-30f)
        val u = -760f + phase * 1520f
        val halfW = 130f
        val peak = f.specularPeak
        val col = { alphaFrac: Float -> AndroidColor.argb((peak * alphaFrac * 255f).toInt().coerceIn(0, 255), 255, 255, 255) }
        p.shader = LinearGradient(
            u - halfW, 0f, u + halfW, 0f,
            intArrayOf(0x00FFFFFF, col(0.15f), col(0.65f), col(1f), col(0.65f), col(0.15f), 0x00FFFFFF),
            floatArrayOf(0f, 0.20f, 0.38f, 0.50f, 0.62f, 0.80f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawRect(u - halfW, -600f, u + halfW, 600f, p)
        p.shader = null
        c.restore()
    }

    // Dot grid texture on upper plate
    p.color = 0x0E0C0C0E
    var gx = cardX + 18f
    while (gx < cardX + cardW) {
        var gy = cardY + 18f
        while (gy < lowerY) {
            c.drawCircle(gx, gy, 1.35f, p)
            gy += 22f
        }
        gx += 22f
    }

    // Display name + Verification Seal + SINGLE Affiliate Badge (Premium+ only)
    p.typeface = bold
    p.textSize = 43f
    p.color = AndroidColor.parseColor("#0C0C0E")
    val nameFm = p.fontMetrics
    val nameTopY = cardY + 42f
    c.drawText(params.displayName, cardX + 40f, nameTopY - nameFm.ascent, p)
    var badgeCursorX = cardX + 40f + p.measureText(params.displayName) + 10f
    if (params.hasSeal) {
        drawVerifiedSealAndroidCanvas(c, badgeCursorX, cardY + 48f, 32f, params.isOrg, params.isGov, phase, animated)
        badgeCursorX += 40f
    }
    if (!params.affiliatedOrg.isNullOrBlank()) {
        drawAffiliateBadgeAndroidCanvas(c, badgeCursorX, cardY + 49f, 30f, params.affiliatedOrg, params.affiliateBitmap)
    }

    p.typeface = regular
    p.textSize = 19f
    p.color = AndroidColor.parseColor("#5E5E66")
    c.drawText(params.joinedLabel, cardX + 40f, cardY + 98f - p.fontMetrics.ascent, p)

    // Top-right borderless finish-adaptive Kruz logo
    val logoCx = cardX + cardW - 74f
    val logoCy = cardY + 66f
    drawKruzMarkAndroidCanvas(c, logoCx - 33f, logoCy - 33f, 66f, f.logoFillHex, f.logoEyeHex)
    p.typeface = bold
    p.textSize = 16f
    p.color = AndroidColor.parseColor("#5E5E66")
    p.textAlign = Paint.Align.CENTER
    c.drawText(params.campusLabel.take(10).uppercase(Locale.US).toCharArray().joinToString(" "), logoCx, logoCy + 36f - p.fontMetrics.ascent, p)
    p.textAlign = Paint.Align.LEFT

    // Dashed perforation seam
    p.style = Paint.Style.STROKE
    p.strokeWidth = 2f
    p.color = f.seamDashHex
    p.pathEffect = DashPathEffect(floatArrayOf(8f, 8f), 0f)
    c.drawLine(cardX + 26f, lowerY + 1f, cardX + cardW - 26f, lowerY + 1f, p)
    p.pathEffect = null
    p.style = Paint.Style.FILL

    // Lower header row (no bullet dot, NO embossed circular Kruz disc)
    p.typeface = bold
    p.textSize = 15f
    p.color = f.mutedHex
    c.drawText(params.identityLabel.uppercase(Locale.US), cardX + 40f, lowerY + 112f - p.fontMetrics.ascent, p)
    p.textSize = 35f
    p.color = f.inkHex
    c.drawText("Profile Pass", cardX + 40f, lowerY + 132f - p.fontMetrics.ascent, p)

    // Architectural corner-bracketed QR code (NO scan shimmer)
    val qrBox = 216f
    val qrPad = 14f
    val qrX = cardX + 40f
    val qrY = lowerY + 190f
    val bLen = 18f
    p.style = Paint.Style.STROKE
    p.strokeWidth = 3f
    p.color = f.mutedHex
    c.drawLine(qrX, qrY + bLen, qrX, qrY, p)
    c.drawLine(qrX, qrY, qrX + bLen, qrY, p)
    c.drawLine(qrX + qrBox - bLen, qrY, qrX + qrBox, qrY, p)
    c.drawLine(qrX + qrBox, qrY, qrX + qrBox, qrY + bLen, p)
    c.drawLine(qrX, qrY + qrBox - bLen, qrX, qrY + qrBox, p)
    c.drawLine(qrX, qrY + qrBox, qrX + bLen, qrY + qrBox, p)
    c.drawLine(qrX + qrBox - bLen, qrY + qrBox, qrX + qrBox, qrY + qrBox, p)
    c.drawLine(qrX + qrBox, qrY + qrBox, qrX + qrBox, qrY + qrBox - bLen, p)
    p.style = Paint.Style.FILL

    val qrInner = qrBox - qrPad * 2f
    val mod = qrInner / params.qr.size.toFloat()
    p.color = f.qrHex
    p.isAntiAlias = false
    for (r in 0 until params.qr.size) {
        val row = params.qr.modules[r]
        for (col in 0 until params.qr.size) {
            if (row[col]) {
                c.drawRect(
                    qrX + qrPad + col * mod,
                    qrY + qrPad + r * mod,
                    qrX + qrPad + (col + 1) * mod + 0.35f,
                    qrY + qrPad + (r + 1) * mod + 0.35f,
                    p,
                )
            }
        }
    }
    p.isAntiAlias = true

    // 3-row hairline-divided spec stack
    val specX = qrX + qrBox + 34f
    val specRight = cardX + cardW - 40f
    val specs = listOf(
        "USERNAME" to "@${params.cleanHandle}",
        "CAMPUS" to params.campusLabel,
        "KRUZ ID" to params.passId,
    )
    specs.forEachIndexed { idx, (lbl, valStr) ->
        val sy = qrY + 8f + idx * 70f
        p.typeface = bold
        p.textSize = 15f
        p.color = f.mutedHex
        c.drawText(lbl, specX, sy - p.fontMetrics.ascent, p)
        p.textSize = 24f
        p.color = f.inkHex
        val trimmed = if (valStr.length > 18) "${valStr.take(17)}…" else valStr
        c.drawText(trimmed, specX, sy + 21f - p.fontMetrics.ascent, p)
        if (idx < 2) {
            p.color = f.dividerHex
            p.strokeWidth = 1.5f
            c.drawLine(specX, sy + 54f, specRight, sy + 54f, p)
        }
    }

    // Grid-aligned footer bar: plain affiliation text (no duplicate badge) + borderless real Code 128B barcode
    val stripLineY = lowerY + 424f
    val stripMidY = lowerY + 453f
    p.color = f.dividerHex
    p.strokeWidth = 1.5f
    c.drawLine(cardX + 40f, stripLineY, cardX + cardW - 40f, stripLineY, p)

    if (!params.affiliatedOrg.isNullOrBlank()) {
        p.textSize = 17f
        p.typeface = regular
        p.color = f.mutedHex
        val fm = p.fontMetrics
        val baseline = stripMidY - (fm.ascent + fm.descent) / 2f
        val prefix = "Affiliated with "
        val prefixW = p.measureText(prefix)
        c.drawText(prefix, cardX + 40f, baseline, p)
        p.typeface = bold
        p.color = f.inkHex
        c.drawText(params.affiliatedOrg.take(22), cardX + 40f + prefixW, baseline, p)
    } else {
        p.typeface = bold
        p.textSize = 13.5f
        p.color = f.mutedHex
        val fm = p.fontMetrics
        c.drawText("K R U Z   P A S S   ·   E S T .   2 0 2 6", cardX + 40f, stripMidY - (fm.ascent + fm.descent) / 2f, p)
    }

    // Borderless Code 128B barcode flush right matching QR contrast color
    val barAreaW = 226f
    val barH = 24f
    val barStartX = cardX + cardW - 40f - barAreaW
    val barTop = stripMidY - barH / 2f
    val modW = barAreaW / params.barcode.totalModules.toFloat()
    p.color = f.qrHex
    p.isAntiAlias = false
    for (bar in params.barcode.bars) {
        c.drawRect(barStartX + bar.x * modW, barTop, barStartX + (bar.x + bar.width) * modW, barTop + barH, p)
    }
    p.isAntiAlias = true

    c.restore() // End unified shell clip

    if (!t.isDark) {
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2f
        p.color = t.cardBorderHex
        c.drawPath(shellPath, p)
        p.style = Paint.Style.FILL
    }

    // Ticket punch notches (r=12)
    p.color = t.backdropHex
    c.drawCircle(cardX, lowerY, 12f, p)
    c.drawCircle(cardX + cardW, lowerY, 12f, p)
    if (!t.isDark) {
        c.save()
        c.clipPath(shellPath)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2f
        p.color = t.cardBorderHex
        c.drawCircle(cardX, lowerY, 12f, p)
        c.drawCircle(cardX + cardW, lowerY, 12f, p)
        p.style = Paint.Style.FILL
        c.restore()
    }

    // Elevated Portrait strictly matching org-only profile frame
    val avSize = 176f
    val avX = STAGE_W / 2f - avSize / 2f
    val avY = lowerY - avSize * 0.52f
    val avR = if (params.isSquareFrame) (avSize * 0.24f) else avSize / 2f
    val collarRect = RectF(avX - 7f, avY - 7f, avX + avSize + 7f, avY + avSize + 7f)
    val avRect = RectF(avX, avY, avX + avSize, avY + avSize)
    p.color = AndroidColor.parseColor("#F6F6F4")
    c.drawRoundRect(collarRect, if (params.isSquareFrame) avR + 7f else (avSize + 14f) / 2f, if (params.isSquareFrame) avR + 7f else (avSize + 14f) / 2f, p)

    if (params.avatarBitmap != null) {
        val bmp = params.avatarBitmap
        val shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val sc = maxOf(avSize / bmp.width.toFloat(), avSize / bmp.height.toFloat())
        val mat = Matrix().apply {
            setScale(sc, sc)
            postTranslate(avX + (avSize - bmp.width * sc) / 2f, avY + (avSize - bmp.height * sc) / 2f)
        }
        shader.setLocalMatrix(mat)
        p.shader = shader
        c.drawRoundRect(avRect, avR, avR, p)
        p.shader = null
    } else {
        p.color = AndroidColor.parseColor("#16161B")
        c.drawRoundRect(avRect, avR, avR, p)
        p.color = AndroidColor.parseColor("#F6F6F4")
        p.typeface = bold
        p.textSize = 64f
        p.textAlign = Paint.Align.CENTER
        val fm = p.fontMetrics
        c.drawText(params.initials, avRect.centerX(), avRect.centerY() - (fm.ascent + fm.descent) / 2f, p)
        p.textAlign = Paint.Align.LEFT
    }

    // Single unified white badge count pill inside upper alabaster plate
    p.typeface = bold
    p.textSize = 18f
    val countW = p.measureText(params.clusterLabel)
    val pillH = 40f
    val discD = 28f
    val pillW = 6f + discD + 9f + countW + 14f
    val pillRight = cardX + cardW - 40f
    val pillLeft = pillRight - pillW
    val pillY = lowerY - 62f
    val pillRect = RectF(pillLeft, pillY, pillRight, pillY + pillH)
    p.color = AndroidColor.WHITE
    c.drawRoundRect(pillRect, pillH / 2f, pillH / 2f, p)
    p.style = Paint.Style.STROKE
    p.strokeWidth = 1.5f
    p.color = 0x1A0C0C0E
    c.drawRoundRect(pillRect, pillH / 2f, pillH / 2f, p)
    p.style = Paint.Style.FILL

    val discCx = pillLeft + 6f + discD / 2f
    val discCy = pillY + pillH / 2f
    p.color = AndroidColor.parseColor("#0C0C0E")
    c.drawCircle(discCx, discCy, discD / 2f, p)
    drawKruzMarkAndroidCanvas(c, discCx - 7f, discCy - 7f, 14f, AndroidColor.parseColor("#FF4F04"), AndroidColor.WHITE)

    p.color = AndroidColor.parseColor("#0C0C0E")
    val pfm = p.fontMetrics
    c.drawText(params.clusterLabel, pillLeft + 6f + discD + 9f, discCy - (pfm.ascent + pfm.descent) / 2f, p)

    // Profile Snapshot strip
    val snapY = 858f
    p.typeface = bold
    p.textSize = 20f
    p.color = t.snapLabelHex
    c.drawText("Profile Snapshot", cardX + 4f, snapY - p.fontMetrics.ascent, p)

    val tileGap = 16f
    val tileW = (cardW - tileGap * 2f) / 3f
    val tileH = 104f
    val tileY = snapY + 36f
    listOf(
        compactPassCount(params.followersCount) to "Followers",
        compactPassCount(params.followingCount) to "Following",
        compactPassCount(params.karmaCount) to "Karma",
    ).forEachIndexed { idx, (num, lbl) ->
        val tx = cardX + idx * (tileW + tileGap)
        val rect = RectF(tx, tileY, tx + tileW, tileY + tileH)
        p.color = if (idx == 0) t.tilePrimaryBgHex else t.tileSecondaryBgHex
        c.drawRoundRect(rect, 24f, 24f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.5f
        p.color = t.tileBorderHex
        c.drawRoundRect(rect, 24f, 24f, p)
        p.style = Paint.Style.FILL
        p.typeface = bold
        p.textSize = 34f
        p.color = t.tileValueHex
        c.drawText(num, tx + 22f, tileY + 20f - p.fontMetrics.ascent, p)
        p.textSize = 18f
        p.color = t.tileLabelHex
        c.drawText(lbl, tx + 22f, tileY + 64f - p.fontMetrics.ascent, p)
    }

    // Quiet footer URL
    p.typeface = bold
    p.textSize = 18f
    p.color = t.footerUrlHex
    p.textAlign = Paint.Align.CENTER
    c.drawText(params.shareUrl.removePrefix("https://").removePrefix("http://"), STAGE_W / 2f, STAGE_H - 40f, p)
    p.textAlign = Paint.Align.LEFT
}

private fun renderKruzPassBitmap(params: PassDrawParams): Bitmap {
    val bmp = Bitmap.createBitmap(PASS_PNG_W, PASS_PNG_H, Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(bmp)
    c.save()
    c.scale(PASS_PNG_W.toFloat() / STAGE_W, PASS_PNG_H.toFloat() / STAGE_H)
    drawKruzPassFrame(c, params, phase = 0f, animated = false)
    c.restore()
    return bmp
}

private fun renderKruzPassPdfBytes(params: PassDrawParams): ByteArray {
    val doc = PdfDocument()
    return try {
        val pageInfo = PdfDocument.PageInfo.Builder(540, 740, 1).create()
        val page = doc.startPage(pageInfo)
        page.canvas.save()
        page.canvas.scale(540f / STAGE_W, 740f / STAGE_H)
        drawKruzPassFrame(page.canvas, params, phase = 0f, animated = false)
        page.canvas.restore()
        doc.finishPage(page)
        val out = ByteArrayOutputStream()
        doc.writeTo(out)
        out.toByteArray()
    } finally {
        doc.close()
    }
}

private fun renderKruzPassMp4File(context: Context, cleanHandle: String, params: PassDrawParams): File? {
    val dir = File(context.cacheDir, "receipts").apply { mkdirs() }
    val safeName = cleanHandle.replace(Regex("[^a-zA-Z0-9_-]"), "").ifBlank { "user" }
    val outFile = File(dir, "kruz-pass-$safeName.mp4")
    if (outFile.exists()) outFile.delete()

    val totalFrames = VIDEO_FPS * VIDEO_SECONDS
    val ok = KruzPassVideoEncoder.encodeMp4(
        outFile = outFile,
        fps = VIDEO_FPS,
        totalFrames = totalFrames,
    ) { canvas, width, height, frameIndex ->
        val phase = frameIndex.toFloat() / totalFrames.toFloat()
        canvas.save()
        canvas.scale(width.toFloat() / STAGE_W, height.toFloat() / STAGE_H)
        drawKruzPassFrame(canvas, params, phase, animated = true)
        canvas.restore()
    }
    return if (ok && outFile.exists() && outFile.length() > 2048L) outFile else null
}

private fun passDecodeOptions(): BitmapFactory.Options = BitmapFactory.Options().apply {
    inScaled = false
    inPreferredConfig = Bitmap.Config.ARGB_8888
}

private fun loadRemoteBitmapForPass(url: String): Bitmap? = runCatching {
    val trimmed = url.trim()
    if (trimmed.startsWith("data:image", ignoreCase = true)) {
        val commaIdx = trimmed.indexOf(',')
        if (commaIdx > 0 && trimmed.substring(0, commaIdx).contains(";base64", ignoreCase = true)) {
            val bytes = Base64.decode(trimmed.substring(commaIdx + 1), Base64.DEFAULT)
            return@runCatching BitmapFactory.decodeByteArray(bytes, 0, bytes.size, passDecodeOptions())
        }
        return@runCatching null
    }
    val conn = (URL(trimmed).openConnection() as HttpURLConnection).apply {
        connectTimeout = 5000
        readTimeout = 5000
        instanceFollowRedirects = true
    }
    conn.inputStream.use { BitmapFactory.decodeStream(it, null, passDecodeOptions()) }
}.getOrNull()

private fun loadAvatarBitmapForPass(context: Context, avatarUrl: String?, @DrawableRes avatarRes: Int?): Bitmap? {
    val cleanUrl = avatarUrl?.trim()?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
    if (cleanUrl != null) {
        if (cleanUrl.startsWith("content://", ignoreCase = true) || cleanUrl.startsWith("file://", ignoreCase = true)) {
            val local = runCatching {
                context.contentResolver.openInputStream(Uri.parse(cleanUrl))?.use {
                    BitmapFactory.decodeStream(it, null, passDecodeOptions())
                }
            }.getOrNull()
            if (local != null) return local
        } else {
            val remote = loadRemoteBitmapForPass(cleanUrl)
            if (remote != null) return remote
        }
    }
    if (avatarRes != null) {
        return runCatching { BitmapFactory.decodeResource(context.resources, avatarRes, passDecodeOptions()) }.getOrNull()
    }
    return null
}

private fun shareFileIntent(context: Context, file: File, mime: String, chooserTitle: String, subject: String, text: String) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, text)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(Intent.createChooser(send, chooserTitle).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
    }
}

private fun writePassPngToCache(context: Context, cleanHandle: String, bitmap: Bitmap): File {
    val dir = File(context.cacheDir, "receipts").apply { mkdirs() }
    val safeName = cleanHandle.replace(Regex("[^a-zA-Z0-9_-]"), "").ifBlank { "user" }
    val file = File(dir, "kruz-pass-$safeName.png")
    FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    return file
}

private fun writePassPdfToCache(context: Context, cleanHandle: String, pdfBytes: ByteArray): File {
    val dir = File(context.cacheDir, "receipts").apply { mkdirs() }
    val safeName = cleanHandle.replace(Regex("[^a-zA-Z0-9_-]"), "").ifBlank { "user" }
    val file = File(dir, "kruz-pass-$safeName.pdf")
    FileOutputStream(file).use { it.write(pdfBytes) }
    return file
}

private fun savePassPngToGallery(context: Context, cleanHandle: String, bitmap: Bitmap): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
    val safeName = cleanHandle.replace(Regex("[^a-zA-Z0-9_-]"), "").ifBlank { "user" }
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "kruz-pass-$safeName-${System.currentTimeMillis()}.png")
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Kruz")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
    return runCatching {
        resolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } ?: error("no stream")
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        true
    }.onFailure { runCatching { resolver.delete(uri, null, null) } }.getOrDefault(false)
}

private fun savePassVideoToGallery(context: Context, cleanHandle: String, mp4File: File): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
    val safeName = cleanHandle.replace(Regex("[^a-zA-Z0-9_-]"), "").ifBlank { "user" }
    val values = ContentValues().apply {
        put(MediaStore.Video.Media.DISPLAY_NAME, "kruz-pass-$safeName-${System.currentTimeMillis()}.mp4")
        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
        put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Kruz")
        put(MediaStore.Video.Media.IS_PENDING, 1)
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return false
    return runCatching {
        resolver.openOutputStream(uri)?.use { out ->
            mp4File.inputStream().use { input -> input.copyTo(out) }
        } ?: error("no stream")
        values.clear()
        values.put(MediaStore.Video.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        true
    }.onFailure { runCatching { resolver.delete(uri, null, null) } }.getOrDefault(false)
}

private fun savePassPdfToDownloads(context: Context, cleanHandle: String, pdfBytes: ByteArray): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
    val safeName = cleanHandle.replace(Regex("[^a-zA-Z0-9_-]"), "").ifBlank { "user" }
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, "kruz-pass-$safeName-${System.currentTimeMillis()}.pdf")
        put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
        put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Kruz")
        put(MediaStore.Downloads.IS_PENDING, 1)
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
    return runCatching {
        resolver.openOutputStream(uri)?.use { it.write(pdfBytes) } ?: error("no stream")
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        true
    }.onFailure { runCatching { resolver.delete(uri, null, null) } }.getOrDefault(false)
}
