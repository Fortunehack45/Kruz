package com.kruz.app.ui.components

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.core.content.FileProvider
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

enum class KruzPassFinish(
    val label: String,
    val swatch: Color,
    val lowerBg: Color,
    val lowerBorder: Color,
    val ink: Color,
    val muted: Color,
    val outline: Color,
    val primaryBtnBg: Color,
    val primaryBtnInk: Color,
    val qrColor: Color,
    val lensColor: Color,
    val lowerBgHex: Int,
    val lowerBorderHex: Int,
    val inkHex: Int,
    val mutedHex: Int,
    val outlineHex: Int,
    val primaryBtnBgHex: Int,
    val primaryBtnInkHex: Int,
    val qrHex: Int,
    val lensHex: Int,
) {
    FLAME(
        label = "Flame",
        swatch = Color(0xFFFF4F04),
        lowerBg = Color(0xFFFF4F04),
        lowerBorder = Color(0x140C0C0E),
        ink = Color(0xFF0C0C0E),
        muted = Color(0xA80C0C0E),
        outline = Color(0x380C0C0E),
        primaryBtnBg = Color(0xFF0C0C0E),
        primaryBtnInk = Color.White,
        qrColor = Color(0xFF0C0C0E),
        lensColor = Color(0xFFFF4F04),
        lowerBgHex = 0xFFFF4F04.toInt(),
        lowerBorderHex = 0x140C0C0E,
        inkHex = 0xFF0C0C0E.toInt(),
        mutedHex = 0xA80C0C0E.toInt(),
        outlineHex = 0x380C0C0E,
        primaryBtnBgHex = 0xFF0C0C0E.toInt(),
        primaryBtnInkHex = 0xFFFFFFFF.toInt(),
        qrHex = 0xFF0C0C0E.toInt(),
        lensHex = 0xFFFF4F04.toInt(),
    ),
    OBSIDIAN(
        label = "Obsidian",
        swatch = Color(0xFF1A1A20),
        lowerBg = Color(0xFF141418),
        lowerBorder = Color(0x1CFFFFFF),
        ink = Color(0xFFF5F5F7),
        muted = Color(0x8FF5F5F7),
        outline = Color(0x2EFFFFFF),
        primaryBtnBg = Color(0xFFFF4F04),
        primaryBtnInk = Color.White,
        qrColor = Color(0xFFF5F5F7),
        lensColor = Color(0xFFFF4F04),
        lowerBgHex = 0xFF141418.toInt(),
        lowerBorderHex = 0x1CFFFFFF,
        inkHex = 0xFFF5F5F7.toInt(),
        mutedHex = 0x8FF5F5F7.toInt(),
        outlineHex = 0x2EFFFFFF,
        primaryBtnBgHex = 0xFFFF4F04.toInt(),
        primaryBtnInkHex = 0xFFFFFFFF.toInt(),
        qrHex = 0xFFF5F5F7.toInt(),
        lensHex = 0xFFFF4F04.toInt(),
    ),
    CHALK(
        label = "Chalk",
        swatch = Color(0xFFECEBE6),
        lowerBg = Color(0xFFECEBE6),
        lowerBorder = Color(0x140C0C0E),
        ink = Color(0xFF0C0C0E),
        muted = Color(0x940C0C0E),
        outline = Color(0x330C0C0E),
        primaryBtnBg = Color(0xFF0C0C0E),
        primaryBtnInk = Color.White,
        qrColor = Color(0xFF0C0C0E),
        lensColor = Color(0xFF0C0C0E),
        lowerBgHex = 0xFFECEBE6.toInt(),
        lowerBorderHex = 0x140C0C0E,
        inkHex = 0xFF0C0C0E.toInt(),
        mutedHex = 0x940C0C0E.toInt(),
        outlineHex = 0x330C0C0E,
        primaryBtnBgHex = 0xFF0C0C0E.toInt(),
        primaryBtnInkHex = 0xFFFFFFFF.toInt(),
        qrHex = 0xFF0C0C0E.toInt(),
        lensHex = 0xFF0C0C0E.toInt(),
    ),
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
    joinedDate: String = "",
    followersCount: Int = 0,
    followingCount: Int = 0,
    karmaCount: Int = 0,
    achievementsCount: Int = 0,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var finish by remember { mutableStateOf(KruzPassFinish.FLAME) }
    var copied by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }
    var exportMenu by remember { mutableStateOf<String?>(null) }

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
    val effectiveSquare = isOrg || isSquareAvatar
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
    val safeDisplayName = displayName.trim().ifBlank { cleanHandle }
    val initials = remember(safeDisplayName, cleanHandle) { computeInitials(safeDisplayName, cleanHandle) }

    val nameParts = remember(safeDisplayName) { safeDisplayName.split(Regex("\\s+")).filter { it.isNotBlank() } }
    val firstNameLine = if (nameParts.size >= 2 && safeDisplayName.length > 11) {
        val mid = (nameParts.size + 1) / 2
        nameParts.take(mid).joinToString(" ")
    } else safeDisplayName
    val secondNameLine = if (nameParts.size >= 2 && safeDisplayName.length > 11) {
        val mid = (nameParts.size + 1) / 2
        nameParts.drop(mid).joinToString(" ")
    } else ""

    val clusterLabel = if (achievementsCount > 0) compactPassCount(achievementsCount) else compactPassCount(followersCount)

    fun sharePassPng() {
        if (busy != null) return
        exportMenu = null
        busy = "share-png"
        scope.launch {
            try {
                val bmp = withContext(Dispatchers.IO) {
                    val avatarBmp = loadAvatarBitmapForPass(context, avatarUrl, avatarRes)
                    renderKruzPassBitmap(
                        firstNameLine = firstNameLine,
                        secondNameLine = secondNameLine,
                        initials = initials,
                        cleanHandle = cleanHandle,
                        shareUrl = shareUrl,
                        passId = passId,
                        campusLabel = campusLabel,
                        joinedLabel = joinedLabel,
                        identityLabel = identityLabel,
                        clusterLabel = clusterLabel,
                        verified = verified,
                        isOrg = isOrg,
                        isGov = isGov,
                        isSquareAvatar = effectiveSquare,
                        followersCount = followersCount,
                        followingCount = followingCount,
                        karmaCount = karmaCount,
                        finish = finish,
                        qr = qr,
                        avatarBitmap = avatarBmp,
                    )
                }
                val file = withContext(Dispatchers.IO) {
                    writePassPngToCache(context, cleanHandle, bmp)
                }
                bmp.recycle()
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "$safeDisplayName (@$cleanHandle) · Kruz Pass")
                    putExtra(
                        Intent.EXTRA_TEXT,
                        if (bio.isNotBlank()) "${bio.trim()}\n$shareUrl" else "Find @$cleanHandle on Kruz\n$shareUrl",
                    )
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(send, "Share Kruz Pass").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(chooser) }
                    .onFailure {
                        KruzShareHelper.shareLink(
                            context,
                            "$safeDisplayName (@$cleanHandle) on Kruz",
                            bio,
                            shareUrl,
                        )
                    }
            } catch (_: Throwable) {
                KruzShareHelper.shareLink(
                    context,
                    "$safeDisplayName (@$cleanHandle) on Kruz",
                    bio,
                    shareUrl,
                )
            } finally {
                busy = null
            }
        }
    }

    fun sharePassPdf() {
        if (busy != null) return
        exportMenu = null
        busy = "share-pdf"
        scope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    val avatarBmp = loadAvatarBitmapForPass(context, avatarUrl, avatarRes)
                    val pdfBytes = renderKruzPassPdfBytes(
                        firstNameLine = firstNameLine,
                        secondNameLine = secondNameLine,
                        initials = initials,
                        cleanHandle = cleanHandle,
                        shareUrl = shareUrl,
                        passId = passId,
                        campusLabel = campusLabel,
                        joinedLabel = joinedLabel,
                        identityLabel = identityLabel,
                        clusterLabel = clusterLabel,
                        verified = verified,
                        isOrg = isOrg,
                        isGov = isGov,
                        isSquareAvatar = effectiveSquare,
                        followersCount = followersCount,
                        followingCount = followingCount,
                        karmaCount = karmaCount,
                        finish = finish,
                        qr = qr,
                        avatarBitmap = avatarBmp,
                    )
                    writePassPdfToCache(context, cleanHandle, pdfBytes)
                }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "$safeDisplayName (@$cleanHandle) · Kruz Pass PDF")
                    putExtra(Intent.EXTRA_TEXT, "Find @$cleanHandle on Kruz\n$shareUrl")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(send, "Share Kruz Pass PDF").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(chooser) }
                    .onFailure { onToast("Could not share Kruz Pass PDF") }
            } catch (_: Throwable) {
                onToast("Could not export Kruz Pass PDF")
            } finally {
                busy = null
            }
        }
    }

    fun savePassPng() {
        if (busy != null) return
        exportMenu = null
        busy = "save-png"
        scope.launch {
            try {
                val bmp = withContext(Dispatchers.IO) {
                    val avatarBmp = loadAvatarBitmapForPass(context, avatarUrl, avatarRes)
                    renderKruzPassBitmap(
                        firstNameLine = firstNameLine,
                        secondNameLine = secondNameLine,
                        initials = initials,
                        cleanHandle = cleanHandle,
                        shareUrl = shareUrl,
                        passId = passId,
                        campusLabel = campusLabel,
                        joinedLabel = joinedLabel,
                        identityLabel = identityLabel,
                        clusterLabel = clusterLabel,
                        verified = verified,
                        isOrg = isOrg,
                        isGov = isGov,
                        isSquareAvatar = effectiveSquare,
                        followersCount = followersCount,
                        followingCount = followingCount,
                        karmaCount = karmaCount,
                        finish = finish,
                        qr = qr,
                        avatarBitmap = avatarBmp,
                    )
                }
                val savedOk = withContext(Dispatchers.IO) {
                    savePassPngToGallery(context, cleanHandle, bmp)
                }
                if (savedOk) {
                    bmp.recycle()
                    onToast("Kruz Pass saved to Pictures/Kruz")
                } else {
                    val file = withContext(Dispatchers.IO) { writePassPngToCache(context, cleanHandle, bmp) }
                    bmp.recycle()
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "image/png"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    runCatching {
                        context.startActivity(
                            Intent.createChooser(send, "Save Kruz Pass").apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            },
                        )
                    }
                    onToast("Choose where to save Kruz Pass")
                }
            } catch (_: Throwable) {
                onToast("Could not export Kruz Pass image")
            } finally {
                busy = null
            }
        }
    }

    fun savePassPdf() {
        if (busy != null) return
        exportMenu = null
        busy = "save-pdf"
        scope.launch {
            try {
                val pdfBytes = withContext(Dispatchers.IO) {
                    val avatarBmp = loadAvatarBitmapForPass(context, avatarUrl, avatarRes)
                    renderKruzPassPdfBytes(
                        firstNameLine = firstNameLine,
                        secondNameLine = secondNameLine,
                        initials = initials,
                        cleanHandle = cleanHandle,
                        shareUrl = shareUrl,
                        passId = passId,
                        campusLabel = campusLabel,
                        joinedLabel = joinedLabel,
                        identityLabel = identityLabel,
                        clusterLabel = clusterLabel,
                        verified = verified,
                        isOrg = isOrg,
                        isGov = isGov,
                        isSquareAvatar = effectiveSquare,
                        followersCount = followersCount,
                        followingCount = followingCount,
                        karmaCount = karmaCount,
                        finish = finish,
                        qr = qr,
                        avatarBitmap = avatarBmp,
                    )
                }
                val savedOk = withContext(Dispatchers.IO) {
                    savePassPdfToDownloads(context, cleanHandle, pdfBytes)
                }
                if (savedOk) {
                    onToast("Kruz Pass PDF saved to Downloads/Kruz")
                } else {
                    val file = withContext(Dispatchers.IO) { writePassPdfToCache(context, cleanHandle, pdfBytes) }
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "application/pdf"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    runCatching {
                        context.startActivity(
                            Intent.createChooser(send, "Save Kruz Pass PDF").apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            },
                        )
                    }
                    onToast("Choose where to save Kruz Pass PDF")
                }
            } catch (_: Throwable) {
                onToast("Could not export Kruz Pass PDF")
            } finally {
                busy = null
            }
        }
    }

    Dialog(
        onDismissRequest = {
            if (exportMenu != null) exportMenu = null else onDismiss()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0B0B0E)),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                // Top Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1B1B20))
                            .border(1.dp, Color(0x14FFFFFF), CircleShape)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = KruzIcons.XBold,
                            contentDescription = "Close",
                            tint = Color(0xFFF5F5F7),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Text(
                        text = "Kruz Pass",
                        color = Color(0xFFF5F5F7),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.3).sp,
                    )
                    Spacer(modifier = Modifier.size(38.dp))
                }

                // Two-tone Physical Pass Stack with portrait cleanly above BOTH plates
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Upper Warm Alabaster Plate (#F6F6F4)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(0f)
                            .clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
                            .background(Color(0xFFF6F6F4))
                            .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 62.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f).padding(end = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Text(
                                        text = firstNameLine,
                                        color = Color(0xFF0C0C0E),
                                        fontSize = 24.sp,
                                        lineHeight = 25.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = (-0.6).sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (secondNameLine.isEmpty() && (verified || isOrg || isGov)) {
                                        VerifiedBadge(size = 16.dp, isOrg = isOrg, isGov = isGov)
                                    }
                                }
                                if (secondNameLine.isNotEmpty()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Text(
                                            text = secondNameLine,
                                            color = Color(0xFF0C0C0E),
                                            fontSize = 24.sp,
                                            lineHeight = 25.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            letterSpacing = (-0.6).sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (verified || isOrg || isGov) {
                                            VerifiedBadge(size = 16.dp, isOrg = isOrg, isGov = isGov)
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(5.dp))
                                Text(
                                    text = joinedLabel,
                                    color = Color(0xFF5E5E66),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                PassVennEmblem(lensColor = finish.lensColor)
                                Text(
                                    text = campusLabel,
                                    color = Color(0xFF5E5E66),
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    // Focal Portrait + Seam-Right Cluster Pill layered strictly ABOVE both plates (zIndex = 2f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(2f)
                            .padding(horizontal = 22.dp)
                            .offset(y = (-52).dp)
                            .height(108.dp),
                    ) {
                        val avatarShape = if (effectiveSquare) RoundedCornerShape(26.dp) else CircleShape
                        Box(
                            modifier = Modifier
                                .size(108.dp)
                                .align(Alignment.Center)
                                .clip(avatarShape)
                                .background(Color(0xFFF6F6F4))
                                .padding(4.dp)
                                .clip(if (effectiveSquare) RoundedCornerShape(22.dp) else CircleShape)
                                .background(Color(0xFF16161B)),
                            contentAlignment = Alignment.Center,
                        ) {
                            val cleanUrl = avatarUrl?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                            if (cleanUrl != null || avatarRes != null) {
                                KruzMediaImage(
                                    resId = avatarRes,
                                    url = cleanUrl,
                                    contentDescription = safeDisplayName,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Text(
                                    text = initials,
                                    color = Color(0xFFF6F6F4),
                                    fontSize = 34.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                            }
                        }

                        // Seam-right mini cluster pill (Kruz mark + badge count / followers)
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(bottom = 26.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .zIndex(2f)
                                    .clip(CircleShape)
                                    .background(Color(0xFF0C0C0E))
                                    .border(2.dp, Color(0xFFF6F6F4), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                PassKruzMark(
                                    modifier = Modifier.size(14.dp),
                                    fill = Color(0xFFFF4F04),
                                    eyeFill = Color.White,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .offset(x = (-8).dp)
                                    .height(30.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFF6F6F4))
                                    .border(1.dp, Color(0x1A0C0C0E), CircleShape)
                                    .padding(start = 14.dp, end = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = clusterLabel,
                                    color = Color(0xFF0C0C0E),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                            }
                        }
                    }

                    // Lower Accent Plate pulled up directly under upper seam (zIndex = 1f)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(1f)
                            .offset(y = (-108).dp)
                            .clip(RoundedCornerShape(28.dp))
                            .background(finish.lowerBg)
                            .border(1.dp, finish.lowerBorder, RoundedCornerShape(28.dp))
                            .padding(start = 24.dp, end = 24.dp, top = 56.dp, bottom = 26.dp),
                    ) {
                        // Top Action Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f).padding(end = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(1.dp),
                            ) {
                                Text(
                                    text = identityLabel,
                                    color = finish.muted,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "Profile Pass",
                                    color = finish.ink,
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = (-0.5).sp,
                                    maxLines = 1,
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                // Copy Link (outlined 38dp)
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .border(1.dp, finish.outline, CircleShape)
                                        .clickable {
                                            KruzShareHelper.copyToClipboard(context, "Kruz profile", shareUrl)
                                            copied = true
                                            onToast("Profile link copied")
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = if (copied) KruzIcons.CheckBold else KruzIcons.LinkSimple,
                                        contentDescription = "Copy link",
                                        tint = finish.ink,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }

                                // Share (opens Image / PDF / Link chooser)
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .alpha(if (busy == "share-png" || busy == "share-pdf") 0.72f else 1f)
                                        .clip(CircleShape)
                                        .background(finish.primaryBtnBg)
                                        .clickable(enabled = busy == null) { exportMenu = "share" },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = KruzIcons.Export,
                                        contentDescription = "Share Kruz Pass",
                                        tint = finish.primaryBtnInk,
                                        modifier = Modifier.size(17.dp),
                                    )
                                }

                                // Download (opens Image / PDF chooser)
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .alpha(if (busy == "save-png" || busy == "save-pdf") 0.72f else 1f)
                                        .clip(CircleShape)
                                        .border(1.dp, finish.outline, CircleShape)
                                        .clickable(enabled = busy == null) { exportMenu = "download" },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    PassDownloadIcon(
                                        tint = finish.ink,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(22.dp))

                        // Main 2-column row: Scannable QR directly on accent plate + 3-row spec stack
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(22.dp),
                        ) {
                            Canvas(modifier = Modifier.size(128.dp)) {
                                val cellW = size.width / qr.size.toFloat()
                                val cellH = size.height / qr.size.toFloat()
                                for (r in 0 until qr.size) {
                                    val row = qr.modules[r]
                                    for (c in 0 until qr.size) {
                                        if (row[c]) {
                                            drawRect(
                                                color = finish.qrColor,
                                                topLeft = Offset(c * cellW, r * cellH),
                                                size = Size(cellW + 0.5f, cellH + 0.5f),
                                            )
                                        }
                                    }
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(11.dp),
                            ) {
                                PassSpecRow("Username", "@$cleanHandle", finish)
                                PassSpecRow("Campus", campusLabel, finish)
                                PassSpecRow("Kruz ID", passId, finish)
                            }
                        }
                    }
                }

                // Lower Matte Snapshot Strip (#0B0B0E), pulled up to compensate seam offset
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset(y = (-108).dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Profile Snapshot",
                            color = Color(0x85F5F5F7),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            KruzPassFinish.values().forEach { item ->
                                val selected = item == finish
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(item.swatch)
                                        .border(
                                            width = if (selected) 2.dp else 1.dp,
                                            color = if (selected) Color.White else Color(0x47FFFFFF),
                                            shape = CircleShape,
                                        )
                                        .clickable { finish = item },
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PassSnapshotTile(
                            value = compactPassCount(followersCount),
                            label = "Followers",
                            primary = true,
                            modifier = Modifier.weight(1f),
                        )
                        PassSnapshotTile(
                            value = compactPassCount(followingCount),
                            label = "Following",
                            primary = false,
                            modifier = Modifier.weight(1f),
                        )
                        PassSnapshotTile(
                            value = compactPassCount(karmaCount),
                            label = "Karma",
                            primary = false,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Text(
                        text = shareUrl.removePrefix("https://").removePrefix("http://"),
                        color = Color(0x5CF5F5F7),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    )
                }
            }

            // Matte PNG / PDF Export Action Sheet
            if (exportMenu != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x9E000000))
                        .clickable { exportMenu = null }
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 22.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 400.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(Color(0xFF141418))
                            .border(1.dp, Color(0x1AFFFFFF), RoundedCornerShape(22.dp))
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
                                color = Color(0xFFF5F5F7),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x14FFFFFF))
                                    .clickable { exportMenu = null },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = KruzIcons.XBold,
                                    contentDescription = "Close options",
                                    tint = Color(0xFFF5F5F7),
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }

                        if (exportMenu == "download") {
                            PassExportRow(
                                title = "Download Image (PNG)",
                                subtitle = "1080 × 1480 high-res card",
                                accent = true,
                                icon = { PassImageGlyph(tint = Color(0xFFFF4F04), modifier = Modifier.size(18.dp)) },
                                onClick = { savePassPng() },
                            )
                            PassExportRow(
                                title = "Download PDF",
                                subtitle = "Print & share-ready PDF",
                                accent = false,
                                icon = { PassPdfGlyph(tint = Color(0xFFF5F5F7), modifier = Modifier.size(18.dp)) },
                                onClick = { savePassPdf() },
                            )
                        } else {
                            PassExportRow(
                                title = "Share as Image (PNG)",
                                subtitle = "Best for socials & chats",
                                accent = true,
                                icon = { PassImageGlyph(tint = Color(0xFFFF4F04), modifier = Modifier.size(18.dp)) },
                                onClick = { sharePassPng() },
                            )
                            PassExportRow(
                                title = "Share as PDF",
                                subtitle = "Send as printable document",
                                accent = false,
                                icon = { PassPdfGlyph(tint = Color(0xFFF5F5F7), modifier = Modifier.size(18.dp)) },
                                onClick = { sharePassPdf() },
                            )
                            PassExportRow(
                                title = "Share Profile Link",
                                subtitle = shareUrl.removePrefix("https://").removePrefix("http://"),
                                accent = false,
                                icon = {
                                    Icon(
                                        imageVector = KruzIcons.LinkSimple,
                                        contentDescription = null,
                                        tint = Color(0xFFF5F5F7),
                                        modifier = Modifier.size(17.dp),
                                    )
                                },
                                onClick = {
                                    exportMenu = null
                                    KruzShareHelper.shareLink(
                                        context,
                                        "$safeDisplayName (@$cleanHandle) on Kruz",
                                        bio,
                                        shareUrl,
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PassExportRow(
    title: String,
    subtitle: String,
    accent: Boolean,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF1B1B21))
            .border(1.dp, Color(0x0FFFFFFF), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(if (accent) Color(0x24FF4F04) else Color(0x14FFFFFF)),
            contentAlignment = Alignment.Center,
        ) {
            icon()
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, color = Color(0xFFF5F5F7), fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = Color(0x85F5F5F7), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun PassSpecRow(label: String, value: String, finish: KruzPassFinish) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = label,
            color = finish.muted,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = value,
            color = finish.ink,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.2).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PassSnapshotTile(
    value: String,
    label: String,
    primary: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (primary) Color(0xFF18181D) else Color(0xFF131317))
            .border(1.dp, Color(0x12FFFFFF), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = value,
            color = Color(0xFFF5F5F7),
            fontSize = 20.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.4).sp,
            maxLines = 1,
        )
        Text(
            text = label,
            color = Color(0x7AF5F5F7),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun PassVennEmblem(lensColor: Color) {
    Canvas(modifier = Modifier.width(64.dp).height(42.dp)) {
        val r = 18.dp.toPx()
        val cy = size.height / 2f
        val cx1 = 23.dp.toPx()
        val cx2 = 41.dp.toPx()
        val stroke = Stroke(width = 1.2.dp.toPx())
        val rightCircle = Path().apply {
            addOval(androidx.compose.ui.geometry.Rect(cx2 - r, cy - r, cx2 + r, cy + r))
        }
        clipPath(rightCircle) {
            drawCircle(color = lensColor, radius = r, center = Offset(cx1, cy))
        }
        drawCircle(color = Color(0xFF141418), radius = r, center = Offset(cx1, cy), style = stroke)
        drawCircle(color = Color(0xFF141418), radius = r, center = Offset(cx2, cy), style = stroke)
    }
}

@Composable
private fun PassKruzMark(modifier: Modifier, fill: Color, eyeFill: Color) {
    Canvas(modifier = modifier) {
        val sx = size.width / 100f
        val sy = size.height / 100f
        scale(sx, sy, pivot = Offset.Zero) {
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
            translate(left = 42.2f, top = 43.2f) {
                rotate(degrees = 23f, pivot = Offset.Zero) {
                    drawRoundRect(
                        color = eyeFill,
                        topLeft = Offset(-2.8f, -6.4f),
                        size = Size(5.6f, 12.8f),
                        cornerRadius = CornerRadius(2.8f, 2.8f),
                    )
                }
            }
            translate(left = 57.8f, top = 43.2f) {
                rotate(degrees = -23f, pivot = Offset.Zero) {
                    drawRoundRect(
                        color = eyeFill,
                        topLeft = Offset(-2.8f, -6.4f),
                        size = Size(5.6f, 12.8f),
                        cornerRadius = CornerRadius(2.8f, 2.8f),
                    )
                }
            }
        }
    }
}

@Composable
private fun PassDownloadIcon(tint: Color, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.13f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawLine(tint, Offset(w * 0.5f, h * 0.14f), Offset(w * 0.5f, h * 0.62f), strokeWidth = sw, cap = StrokeCap.Round)
        val chevron = Path().apply {
            moveTo(w * 0.28f, h * 0.42f)
            lineTo(w * 0.5f, h * 0.64f)
            lineTo(w * 0.72f, h * 0.42f)
        }
        drawPath(chevron, color = tint, style = stroke)
        val tray = Path().apply {
            moveTo(w * 0.16f, h * 0.62f)
            lineTo(w * 0.16f, h * 0.84f)
            lineTo(w * 0.84f, h * 0.84f)
            lineTo(w * 0.84f, h * 0.62f)
        }
        drawPath(tray, color = tint, style = stroke)
    }
}

@Composable
private fun PassImageGlyph(tint: Color, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.10f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.12f, h * 0.16f),
            size = Size(w * 0.76f, h * 0.68f),
            cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
            style = stroke,
        )
        drawCircle(color = tint, radius = w * 0.08f, center = Offset(w * 0.34f, h * 0.38f))
        val ridge = Path().apply {
            moveTo(w * 0.16f, h * 0.74f)
            lineTo(w * 0.42f, h * 0.52f)
            lineTo(w * 0.60f, h * 0.66f)
            lineTo(w * 0.74f, h * 0.54f)
            lineTo(w * 0.86f, h * 0.70f)
        }
        drawPath(ridge, color = tint, style = stroke)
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
        drawLine(tint, Offset(w * 0.34f, h * 0.54f), Offset(w * 0.68f, h * 0.54f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.34f, h * 0.70f), Offset(w * 0.58f, h * 0.70f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

private fun loadAvatarBitmapForPass(
    context: Context,
    avatarUrl: String?,
    @DrawableRes avatarRes: Int?,
): Bitmap? {
    val cleanUrl = avatarUrl?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
    if (cleanUrl != null) {
        runCatching {
            val conn = (URL(cleanUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4500
                readTimeout = 4500
                instanceFollowRedirects = true
            }
            conn.inputStream.use { input ->
                val bmp = BitmapFactory.decodeStream(input)
                if (bmp != null) return bmp
            }
        }
    }
    if (avatarRes != null) {
        return runCatching { BitmapFactory.decodeResource(context.resources, avatarRes) }.getOrNull()
    }
    return null
}

private fun writePassPngToCache(context: Context, cleanHandle: String, bitmap: Bitmap): File {
    val dir = File(context.cacheDir, "receipts").apply { mkdirs() }
    val safeName = cleanHandle.replace(Regex("[^a-zA-Z0-9_-]"), "").ifBlank { "user" }
    val file = File(dir, "kruz-pass-$safeName.png")
    FileOutputStream(file).use { out ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
    }
    return file
}

private fun writePassPdfToCache(context: Context, cleanHandle: String, pdfBytes: ByteArray): File {
    val dir = File(context.cacheDir, "receipts").apply { mkdirs() }
    val safeName = cleanHandle.replace(Regex("[^a-zA-Z0-9_-]"), "").ifBlank { "user" }
    val file = File(dir, "kruz-pass-$safeName.pdf")
    FileOutputStream(file).use { out ->
        out.write(pdfBytes)
    }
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
        resolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        } ?: error("no stream")
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        true
    }.onFailure {
        runCatching { resolver.delete(uri, null, null) }
    }.getOrDefault(false)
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
        resolver.openOutputStream(uri)?.use { out ->
            out.write(pdfBytes)
        } ?: error("no stream")
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        true
    }.onFailure {
        runCatching { resolver.delete(uri, null, null) }
    }.getOrDefault(false)
}

private fun renderKruzPassBitmap(
    firstNameLine: String,
    secondNameLine: String,
    initials: String,
    cleanHandle: String,
    shareUrl: String,
    passId: String,
    campusLabel: String,
    joinedLabel: String,
    identityLabel: String,
    clusterLabel: String,
    verified: Boolean,
    isOrg: Boolean,
    isGov: Boolean,
    isSquareAvatar: Boolean,
    followersCount: Int,
    followingCount: Int,
    karmaCount: Int,
    finish: KruzPassFinish,
    qr: KruzQrEncoder.QrMatrix,
    avatarBitmap: Bitmap?,
): Bitmap {
    val bmp = Bitmap.createBitmap(1080, 1480, Bitmap.Config.ARGB_8888)
    drawKruzPassContent(
        c = AndroidCanvas(bmp),
        firstNameLine = firstNameLine,
        secondNameLine = secondNameLine,
        initials = initials,
        cleanHandle = cleanHandle,
        shareUrl = shareUrl,
        passId = passId,
        campusLabel = campusLabel,
        joinedLabel = joinedLabel,
        identityLabel = identityLabel,
        clusterLabel = clusterLabel,
        verified = verified,
        isOrg = isOrg,
        isGov = isGov,
        isSquareAvatar = isSquareAvatar,
        followersCount = followersCount,
        followingCount = followingCount,
        karmaCount = karmaCount,
        finish = finish,
        qr = qr,
        avatarBitmap = avatarBitmap,
    )
    return bmp
}

private fun renderKruzPassPdfBytes(
    firstNameLine: String,
    secondNameLine: String,
    initials: String,
    cleanHandle: String,
    shareUrl: String,
    passId: String,
    campusLabel: String,
    joinedLabel: String,
    identityLabel: String,
    clusterLabel: String,
    verified: Boolean,
    isOrg: Boolean,
    isGov: Boolean,
    isSquareAvatar: Boolean,
    followersCount: Int,
    followingCount: Int,
    karmaCount: Int,
    finish: KruzPassFinish,
    qr: KruzQrEncoder.QrMatrix,
    avatarBitmap: Bitmap?,
): ByteArray {
    val doc = PdfDocument()
    return try {
        val pageInfo = PdfDocument.PageInfo.Builder(540, 740, 1).create()
        val page = doc.startPage(pageInfo)
        page.canvas.save()
        page.canvas.scale(0.5f, 0.5f)
        drawKruzPassContent(
            c = page.canvas,
            firstNameLine = firstNameLine,
            secondNameLine = secondNameLine,
            initials = initials,
            cleanHandle = cleanHandle,
            shareUrl = shareUrl,
            passId = passId,
            campusLabel = campusLabel,
            joinedLabel = joinedLabel,
            identityLabel = identityLabel,
            clusterLabel = clusterLabel,
            verified = verified,
            isOrg = isOrg,
            isGov = isGov,
            isSquareAvatar = isSquareAvatar,
            followersCount = followersCount,
            followingCount = followingCount,
            karmaCount = karmaCount,
            finish = finish,
            qr = qr,
            avatarBitmap = avatarBitmap,
        )
        page.canvas.restore()
        doc.finishPage(page)
        val out = ByteArrayOutputStream()
        doc.writeTo(out)
        out.toByteArray()
    } finally {
        doc.close()
    }
}

private fun drawKruzPassContent(
    c: AndroidCanvas,
    firstNameLine: String,
    secondNameLine: String,
    initials: String,
    cleanHandle: String,
    shareUrl: String,
    passId: String,
    campusLabel: String,
    joinedLabel: String,
    identityLabel: String,
    clusterLabel: String,
    verified: Boolean,
    isOrg: Boolean,
    isGov: Boolean,
    isSquareAvatar: Boolean,
    followersCount: Int,
    followingCount: Int,
    karmaCount: Int,
    finish: KruzPassFinish,
    qr: KruzQrEncoder.QrMatrix,
    avatarBitmap: Bitmap?,
) {
    val width = 1080f
    val height = 1480f
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val bold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    val regular = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)

    // Matte obsidian backdrop
    c.drawColor(AndroidColor.parseColor("#0B0B0E"))

    // Top wordmark
    p.typeface = bold
    p.textSize = 44f
    p.color = AndroidColor.parseColor("#F5F5F7")
    p.textAlign = Paint.Align.CENTER
    c.drawText("Kruz Pass", width / 2f, 112f, p)
    p.textAlign = Paint.Align.LEFT

    val cardLeft = 72f
    val cardRight = width - 72f
    val cardW = cardRight - cardLeft
    val upperTop = 166f
    val upperBottom = 640f

    // Upper warm alabaster plate (#F6F6F4)
    val upperRect = RectF(cardLeft, upperTop, cardRight, upperBottom)
    val upperPath = AndroidPath().apply {
        addRoundRect(
            upperRect,
            floatArrayOf(72f, 72f, 72f, 72f, 0f, 0f, 0f, 0f),
            AndroidPath.Direction.CW,
        )
    }
    p.style = Paint.Style.FILL
    p.color = AndroidColor.parseColor("#F6F6F4")
    c.drawPath(upperPath, p)

    // Name stack (left)
    p.typeface = bold
    p.textSize = 54f
    p.color = AndroidColor.parseColor("#0C0C0E")
    val nameX = cardLeft + 52f
    c.drawText(firstNameLine, nameX, upperTop + 106f, p)
    var nameEndX = nameX + p.measureText(firstNameLine)
    var badgeY = upperTop + 88f
    if (secondNameLine.isNotEmpty()) {
        c.drawText(secondNameLine, nameX, upperTop + 168f, p)
        nameEndX = nameX + p.measureText(secondNameLine)
        badgeY = upperTop + 150f
    }
    if (verified || isOrg || isGov) {
        val badgeColor = if (isGov) AndroidColor.parseColor("#9E8278") else AndroidColor.parseColor("#FF4F04")
        p.color = badgeColor
        c.drawCircle(nameEndX + 26f, badgeY, 17f, p)
        p.style = Paint.Style.STROKE
        p.color = AndroidColor.WHITE
        p.strokeWidth = 4.5f
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        val ck = AndroidPath().apply {
            moveTo(nameEndX + 18f, badgeY + 1f)
            lineTo(nameEndX + 24f, badgeY + 7f)
            lineTo(nameEndX + 35f, badgeY - 6f)
        }
        c.drawPath(ck, p)
        p.style = Paint.Style.FILL
    }
    p.typeface = regular
    p.textSize = 27f
    p.color = AndroidColor.parseColor("#5E5E66")
    c.drawText(joinedLabel, nameX, if (secondNameLine.isNotEmpty()) upperTop + 218f else upperTop + 158f, p)

    // Venn emblem (right)
    val vr = 36f
    val vcy = upperTop + 88f
    val vcx2 = cardRight - 52f - vr
    val vcx1 = vcx2 - 42f
    val rightClip = AndroidPath().apply { addCircle(vcx2, vcy, vr, AndroidPath.Direction.CW) }
    c.save()
    c.clipPath(rightClip)
    p.style = Paint.Style.FILL
    p.color = finish.lensHex
    c.drawCircle(vcx1, vcy, vr, p)
    c.restore()
    p.style = Paint.Style.STROKE
    p.strokeWidth = 2.4f
    p.color = AndroidColor.parseColor("#141418")
    c.drawCircle(vcx1, vcy, vr, p)
    c.drawCircle(vcx2, vcy, vr, p)
    p.style = Paint.Style.FILL
    p.typeface = bold
    p.textSize = 24f
    p.color = AndroidColor.parseColor("#5E5E66")
    p.textAlign = Paint.Align.RIGHT
    c.drawText(campusLabel, cardRight - 52f, upperTop + 162f, p)
    p.textAlign = Paint.Align.LEFT

    // Lower accent plate
    val lowerTop = 602f
    val lowerBottom = 1138f
    val lowerRect = RectF(cardLeft, lowerTop, cardRight, lowerBottom)
    p.color = finish.lowerBgHex
    c.drawRoundRect(lowerRect, 66f, 66f, p)
    p.style = Paint.Style.STROKE
    p.strokeWidth = 2f
    p.color = finish.lowerBorderHex
    c.drawRoundRect(lowerRect, 66f, 66f, p)
    p.style = Paint.Style.FILL

    // Centered portrait drawn AFTER both plates so it sits cleanly over the transition seam
    val avatarSize = 270f
    val avatarLeft = (width - avatarSize) / 2f
    val avatarTop = 360f
    val collarPad = 10f
    val collarRect = RectF(avatarLeft - collarPad, avatarTop - collarPad, avatarLeft + avatarSize + collarPad, avatarTop + avatarSize + collarPad)
    val avatarRect = RectF(avatarLeft, avatarTop, avatarLeft + avatarSize, avatarTop + avatarSize)
    p.color = AndroidColor.parseColor("#F6F6F4")
    if (isSquareAvatar) {
        c.drawRoundRect(collarRect, 66f, 66f, p)
    } else {
        c.drawOval(collarRect, p)
    }

    if (avatarBitmap != null) {
        val shader = BitmapShader(avatarBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val scaleVal = maxOf(avatarSize / avatarBitmap.width.toFloat(), avatarSize / avatarBitmap.height.toFloat())
        val mat = Matrix().apply {
            setScale(scaleVal, scaleVal)
            val dx = avatarLeft + (avatarSize - avatarBitmap.width * scaleVal) / 2f
            val dy = avatarTop + (avatarSize - avatarBitmap.height * scaleVal) / 2f
            postTranslate(dx, dy)
        }
        shader.setLocalMatrix(mat)
        p.shader = shader
        if (isSquareAvatar) {
            c.drawRoundRect(avatarRect, 56f, 56f, p)
        } else {
            c.drawOval(avatarRect, p)
        }
        p.shader = null
    } else {
        p.color = AndroidColor.parseColor("#16161B")
        if (isSquareAvatar) {
            c.drawRoundRect(avatarRect, 56f, 56f, p)
        } else {
            c.drawOval(avatarRect, p)
        }
        p.color = AndroidColor.parseColor("#F5F5F7")
        p.typeface = bold
        p.textSize = 78f
        p.textAlign = Paint.Align.CENTER
        val fm = p.fontMetrics
        val cy = avatarRect.centerY() - (fm.ascent + fm.descent) / 2f
        c.drawText(initials, avatarRect.centerX(), cy, p)
        p.textAlign = Paint.Align.LEFT
    }

    // Seam-right cluster pill (dark Kruz disc + alabaster badge pill)
    p.typeface = bold
    p.textSize = 26f
    val pillTextW = p.measureText(clusterLabel)
    val pillW = pillTextW + 96f
    val pillH = 68f
    val pillRight = cardRight - 52f
    val pillLeft = pillRight - pillW
    val pillTop = 516f
    val pillRect = RectF(pillLeft + 26f, pillTop, pillRight, pillTop + pillH)
    p.color = AndroidColor.parseColor("#F6F6F4")
    c.drawRoundRect(pillRect, pillH / 2f, pillH / 2f, p)
    p.style = Paint.Style.STROKE
    p.strokeWidth = 2f
    p.color = 0x1A0C0C0E
    c.drawRoundRect(pillRect, pillH / 2f, pillH / 2f, p)
    p.style = Paint.Style.FILL
    p.color = AndroidColor.parseColor("#0C0C0E")
    val pfm = p.fontMetrics
    c.drawText(clusterLabel, pillLeft + 76f, pillRect.centerY() - (pfm.ascent + pfm.descent) / 2f, p)

    val discCx = pillLeft + 34f
    val discCy = pillTop + pillH / 2f
    p.color = AndroidColor.parseColor("#0C0C0E")
    c.drawCircle(discCx, discCy, 34f, p)
    p.style = Paint.Style.STROKE
    p.strokeWidth = 4f
    p.color = AndroidColor.parseColor("#F6F6F4")
    c.drawCircle(discCx, discCy, 34f, p)
    p.style = Paint.Style.FILL
    drawKruzMarkAndroidCanvas(c, discCx - 16f, discCy - 17f, 32f, AndroidColor.parseColor("#FF4F04"), AndroidColor.WHITE)

    // Lower header row
    p.typeface = bold
    p.textSize = 26f
    p.color = finish.mutedHex
    c.drawText(identityLabel, cardLeft + 56f, lowerTop + 114f, p)
    p.textSize = 50f
    p.color = finish.inkHex
    c.drawText("Profile Pass", cardLeft + 56f, lowerTop + 168f, p)

    // Decorative primary mark badge
    p.color = finish.primaryBtnBgHex
    c.drawCircle(cardRight - 98f, lowerTop + 138f, 40f, p)
    drawKruzMarkAndroidCanvas(c, cardRight - 116f, lowerTop + 119f, 36f, finish.primaryBtnInkHex, finish.primaryBtnBgHex)

    // QR directly on accent plate (no white box)
    val qrSize = 290f
    val qrLeft = cardLeft + 56f
    val qrTop = lowerTop + 212f
    val cell = qrSize / qr.size.toFloat()
    p.color = finish.qrHex
    for (r in 0 until qr.size) {
        val row = qr.modules[r]
        for (col in 0 until qr.size) {
            if (row[col]) {
                c.drawRect(
                    qrLeft + col * cell,
                    qrTop + r * cell,
                    qrLeft + (col + 1) * cell + 0.6f,
                    qrTop + (r + 1) * cell + 0.6f,
                    p,
                )
            }
        }
    }

    // 3-row spec stack beside QR
    val specX = qrLeft + qrSize + 56f
    val specs = listOf(
        "Username" to "@$cleanHandle",
        "Campus" to campusLabel,
        "Kruz ID" to passId,
    )
    specs.forEachIndexed { i, (label, value) ->
        val y = qrTop + 44f + i * 98f
        p.typeface = bold
        p.textSize = 24f
        p.color = finish.mutedHex
        c.drawText(label, specX, y, p)
        p.textSize = 35f
        p.color = finish.inkHex
        val trimmed = if (value.length > 20) "${value.take(19)}…" else value
        c.drawText(trimmed, specX, y + 42f, p)
    }

    // Lower matte snapshot strip
    p.typeface = bold
    p.textSize = 27f
    p.color = 0x85F5F5F7.toInt()
    c.drawText("Profile Snapshot", cardLeft + 8f, 1206f, p)

    val tileGap = 24f
    val tileW = (cardW - tileGap * 2f) / 3f
    val tileTop = 1236f
    val tileH = 148f
    val stats = listOf(
        compactPassCount(followersCount) to "Followers",
        compactPassCount(followingCount) to "Following",
        compactPassCount(karmaCount) to "Karma",
    )
    stats.forEachIndexed { idx, (valStr, lbl) ->
        val tx = cardLeft + idx * (tileW + tileGap)
        val rect = RectF(tx, tileTop, tx + tileW, tileTop + tileH)
        p.color = if (idx == 0) AndroidColor.parseColor("#18181D") else AndroidColor.parseColor("#131317")
        c.drawRoundRect(rect, 34f, 34f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2f
        p.color = 0x12FFFFFF
        c.drawRoundRect(rect, 34f, 34f, p)
        p.style = Paint.Style.FILL
        p.typeface = bold
        p.textSize = 48f
        p.color = AndroidColor.parseColor("#F5F5F7")
        c.drawText(valStr, tx + 32f, tileTop + 78f, p)
        p.textSize = 25f
        p.color = 0x7AF5F5F7.toInt()
        c.drawText(lbl, tx + 32f, tileTop + 118f, p)
    }

    // Quiet footer URL
    p.typeface = bold
    p.textSize = 23f
    p.color = 0x66F5F5F7.toInt()
    p.textAlign = Paint.Align.CENTER
    c.drawText(shareUrl.removePrefix("https://").removePrefix("http://"), width / 2f, height - 48f, p)
    p.textAlign = Paint.Align.LEFT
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
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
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
