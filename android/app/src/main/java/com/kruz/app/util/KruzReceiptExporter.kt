package com.kruz.app.util

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.kruz.app.model.CashLedgerEntryItem
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

data class KruzReceiptData(
    val id: String,
    val reference: String,
    val entryType: String,
    val status: String,
    val amountKobo: Long,
    val title: String,
    val subtitle: String,
    val note: String = "",
    val createdAtIso: String = "",
    val availableAtIso: String = "",
    val channelLabel: String = "",
)

fun receiptTypeLabel(entryType: String): String = when {
    entryType == "wallet_deposit" -> "Wallet Deposit"
    entryType == "p2p_sent" -> "Money Sent"
    entryType == "p2p_received" -> "Money Received"
    entryType == "creator_tip" -> "Creator Tip Received"
    entryType == "tip_sent" -> "Creator Tip Sent"
    entryType == "subscription_earned" -> "Subscription Earned"
    entryType == "subscription_sent" -> "Creator Subscription"
    entryType == "content_reward" -> "Content Reward"
    entryType.startsWith("withdrawal") -> "Bank Withdrawal"
    else -> "Wallet Transaction"
}

fun receiptStatusLabel(status: String): String = when (status.lowercase(Locale.US)) {
    "available", "completed", "success", "paid", "settled" -> "Completed"
    "pending", "processing" -> "Pending"
    "failed", "rejected", "reversed" -> "Failed"
    else -> status.replaceFirstChar { it.uppercase() }.ifBlank { "Completed" }
}

fun formatReceiptNgn(kobo: Long): String {
    val absVal = abs(kobo) / 100.0
    val sign = if (kobo < 0L) "-" else "+"
    return "${sign}₦${String.format(Locale.US, "%,.2f", absVal)}"
}

fun formatReceiptDate(iso: String): String {
    if (iso.isBlank()) return ""
    return runCatching {
        val instant = Instant.parse(iso)
        val zdt = instant.atZone(ZoneId.systemDefault())
        val fmt = DateTimeFormatter.ofPattern("d MMM yyyy · h:mm a", Locale.US)
        zdt.format(fmt)
    }.getOrElse {
        iso.take(19).replace("T", " ")
    }
}

fun CashLedgerEntryItem.toReceiptData(): KruzReceiptData {
    val cleanRef = reference.ifBlank { sourceRef.substringAfter(":", sourceRef) }.ifBlank { id.take(12) }
    val channel = when {
        entryType == "wallet_deposit" -> "Bank Transfer / USSD"
        entryType == "p2p_sent" || entryType == "p2p_received" -> "Kruz Cash Wallet"
        entryType.startsWith("withdrawal") -> "Nigerian Bank Transfer"
        entryType == "creator_tip" || entryType == "tip_sent" -> "Kruz Creator Tips"
        entryType.startsWith("subscription") -> "Kruz Subscriptions"
        entryType == "content_reward" -> "Content Rewards Pool"
        else -> ""
    }
    return KruzReceiptData(
        id = id,
        reference = cleanRef,
        entryType = entryType,
        status = status,
        amountKobo = amountKobo,
        title = title,
        subtitle = subtitle,
        note = note,
        createdAtIso = createdAt,
        availableAtIso = availableAt,
        channelLabel = channel,
    )
}

private fun safeReceiptSlug(ref: String): String {
    val clean = ref.replace(Regex("[^A-Za-z0-9_-]"), "").take(28)
    return clean.ifBlank { System.currentTimeMillis().toString() }
}

private fun buildReceiptRows(data: KruzReceiptData): List<Pair<String, String>> {
    val rows = mutableListOf<Pair<String, String>>()
    if (data.title.isNotBlank()) rows.add("Description" to data.title)
    if (data.subtitle.isNotBlank()) rows.add("Details" to data.subtitle)
    if (data.note.isNotBlank() && !data.note.equals(data.subtitle, ignoreCase = true)) {
        rows.add("Note" to data.note)
    }
    if (data.channelLabel.isNotBlank()) rows.add("Channel" to data.channelLabel)
    val dateStr = formatReceiptDate(data.createdAtIso)
    if (dateStr.isNotBlank()) rows.add("Date & Time" to dateStr)
    val settlement = when (data.status.lowercase(Locale.US)) {
        "pending", "processing" -> {
            val clearDate = formatReceiptDate(data.availableAtIso)
            if (clearDate.isNotBlank()) "Clears $clearDate" else "Pending hold"
        }
        "failed", "rejected" -> "Reversed / Failed"
        else -> "Available now"
    }
    rows.add("Settlement" to settlement)
    val displayRef = data.reference.ifBlank { data.id.take(12) }
    if (displayRef.isNotBlank()) rows.add("Reference" to displayRef)
    return rows
}

private fun drawKruzLogo(canvas: Canvas, left: Float, top: Float, size: Float) {
    val s = size / 100f
    canvas.save()
    canvas.translate(left, top)
    canvas.scale(s, s)

    val triPath = Path().apply {
        moveTo(44.8f, 18.8f)
        quadTo(50f, 10f, 55.2f, 18.8f)
        lineTo(89.2f, 78.6f)
        quadTo(94.2f, 87.3f, 84.2f, 87.3f)
        lineTo(15.8f, 87.3f)
        quadTo(5.8f, 87.3f, 10.8f, 78.6f)
        close()
    }
    val triPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF5A36")
        style = Paint.Style.FILL
    }
    canvas.drawPath(triPath, triPaint)

    val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    canvas.save()
    canvas.rotate(23f, 42.2f, 43.2f)
    canvas.drawRoundRect(RectF(39.4f, 36.8f, 45.0f, 49.6f), 2.8f, 2.8f, eyePaint)
    canvas.restore()

    canvas.save()
    canvas.rotate(-23f, 57.8f, 43.2f)
    canvas.drawRoundRect(RectF(55.0f, 36.8f, 60.6f, 49.6f), 2.8f, 2.8f, eyePaint)
    canvas.restore()

    canvas.restore()
}

/** Shared high-craft Kruz Pay receipt renderer used for both PNG Bitmap and Vector PdfDocument. */
fun drawReceiptOnCanvas(canvas: Canvas, width: Float, height: Float, data: KruzReceiptData) {
    val sc = width / 1080f
    val bgOuter = Color.parseColor("#F5F5F7")
    val cardWhite = Color.WHITE
    val borderColor = Color.parseColor("#E6E6EC")
    val brandColor = Color.parseColor("#FF5A36")
    val inkPrimary = Color.parseColor("#121216")
    val inkSecondary = Color.parseColor("#5A5A66")
    val inkMuted = Color.parseColor("#7B7B88")
    val dividerColor = Color.parseColor("#DDDDE5")
    val subtleBg = Color.parseColor("#F4F4F7")

    val statusLower = data.status.lowercase(Locale.US)
    val isPending = statusLower == "pending" || statusLower == "processing"
    val isFailed = statusLower == "failed" || statusLower == "rejected" || statusLower == "reversed"
    val statusBg = when {
        isFailed -> Color.parseColor("#FEE2E2")
        isPending -> Color.parseColor("#FFF0EC")
        else -> Color.parseColor("#E6F7EF")
    }
    val statusInk = when {
        isFailed -> Color.parseColor("#DC2626")
        isPending -> brandColor
        else -> Color.parseColor("#10B981")
    }
    val amountColor = when {
        isFailed -> Color.parseColor("#DC2626")
        data.amountKobo >= 0L && !isPending -> Color.parseColor("#10B981")
        else -> inkPrimary
    }

    // Outer background
    canvas.drawColor(bgOuter)

    // Centered receipt card
    val cardLeft = 72f * sc
    val cardTop = 76f * sc
    val cardRight = width - 72f * sc
    val cardBottom = height - 76f * sc
    val cardRadius = 40f * sc
    val cardRect = RectF(cardLeft, cardTop, cardRight, cardBottom)

    val cardFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = cardWhite
        style = Paint.Style.FILL
    }
    val cardStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = borderColor
        style = Paint.Style.STROKE
        strokeWidth = 2f * sc
    }
    canvas.drawRoundRect(cardRect, cardRadius, cardRadius, cardFill)

    // Clip card for bottom accent stripe
    canvas.save()
    val clipPath = Path().apply {
        addRoundRect(cardRect, cardRadius, cardRadius, Path.Direction.CW)
    }
    canvas.clipPath(clipPath)

    // Bottom Kruz orange accent stripe
    val stripePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = brandColor
        style = Paint.Style.FILL
    }
    canvas.drawRect(cardLeft, cardBottom - 12f * sc, cardRight, cardBottom, stripePaint)
    canvas.restore()

    canvas.drawRoundRect(cardRect, cardRadius, cardRadius, cardStroke)

    val innerLeft = cardLeft + 64f * sc
    val innerRight = cardRight - 64f * sc
    val innerWidth = innerRight - innerLeft
    var y = cardTop + 66f * sc

    // Header: Kruz triangle + "Kruz Pay" | "RECEIPT" pill
    val logoSize = 54f * sc
    drawKruzLogo(canvas, innerLeft, y, logoSize)

    val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = inkPrimary
        textSize = 40f * sc
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    canvas.drawText("Kruz Pay", innerLeft + logoSize + 18f * sc, y + 40f * sc, brandPaint)

    val tagText = "RECEIPT"
    val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = inkSecondary
        textSize = 22f * sc
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        letterSpacing = 0.08f
    }
    val tagW = tagPaint.measureText(tagText)
    val tagPadH = 24f * sc
    val tagH = 44f * sc
    val tagRect = RectF(innerRight - tagW - tagPadH * 2f, y + 5f * sc, innerRight, y + 5f * sc + tagH)
    canvas.drawRoundRect(tagRect, tagH / 2f, tagH / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = subtleBg })
    val tagMetrics = tagPaint.fontMetrics
    canvas.drawText(
        tagText,
        tagRect.left + tagPadH,
        tagRect.centerY() - (tagMetrics.ascent + tagMetrics.descent) / 2f,
        tagPaint,
    )

    y += 118f * sc

    // Thin top divider
    canvas.drawLine(
        innerLeft,
        y,
        innerRight,
        y,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = borderColor
            strokeWidth = 2f * sc
        },
    )
    y += 72f * sc

    // Centered status pill
    val statusText = receiptStatusLabel(data.status)
    val statusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = statusInk
        textSize = 26f * sc
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val sTextW = statusPaint.measureText(statusText)
    val sPadH = 28f * sc
    val dotR = 7f * sc
    val dotGap = 12f * sc
    val sPillW = sTextW + sPadH * 2f + dotR * 2f + dotGap
    val sPillH = 52f * sc
    val sPillLeft = (width - sPillW) / 2f
    val sPillRect = RectF(sPillLeft, y, sPillLeft + sPillW, y + sPillH)
    canvas.drawRoundRect(sPillRect, sPillH / 2f, sPillH / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = statusBg })
    canvas.drawCircle(
        sPillRect.left + sPadH + dotR,
        sPillRect.centerY(),
        dotR,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = statusInk },
    )
    val sFm = statusPaint.fontMetrics
    canvas.drawText(
        statusText,
        sPillRect.left + sPadH + dotR * 2f + dotGap,
        sPillRect.centerY() - (sFm.ascent + sFm.descent) / 2f,
        statusPaint,
    )

    y += sPillH + 46f * sc

    // Hero amount
    val amtText = formatReceiptNgn(data.amountKobo)
    val amtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = amountColor
        textSize = 86f * sc
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    val maxAmtWidth = innerWidth - 16f * sc
    while (amtPaint.measureText(amtText) > maxAmtWidth && amtPaint.textSize > 44f * sc) {
        amtPaint.textSize -= 4f * sc
    }
    val amtFm = amtPaint.fontMetrics
    canvas.drawText(amtText, width / 2f, y - amtFm.ascent, amtPaint)
    y += (amtFm.descent - amtFm.ascent) + 18f * sc

    // Transaction type subtitle
    val typeText = receiptTypeLabel(data.entryType)
    val typePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = inkSecondary
        textSize = 31f * sc
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }
    val tFm = typePaint.fontMetrics
    canvas.drawText(typeText, width / 2f, y - tFm.ascent, typePaint)
    y += (tFm.descent - tFm.ascent) + 58f * sc

    // Dashed tear divider + semicircular edge notches
    val notchR = 20f * sc
    val notchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = bgOuter
        style = Paint.Style.FILL
    }
    canvas.drawCircle(cardLeft, y, notchR, notchPaint)
    canvas.drawCircle(cardRight, y, notchR, notchPaint)
    canvas.drawArc(
        RectF(cardLeft - notchR, y - notchR, cardLeft + notchR, y + notchR),
        -90f,
        180f,
        false,
        cardStroke,
    )
    canvas.drawArc(
        RectF(cardRight - notchR, y - notchR, cardRight + notchR, y + notchR),
        90f,
        180f,
        false,
        cardStroke,
    )
    val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = dividerColor
        strokeWidth = 2.5f * sc
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(12f * sc, 10f * sc), 0f)
    }
    canvas.drawLine(cardLeft + notchR + 18f * sc, y, cardRight - notchR - 18f * sc, y, dashPaint)
    y += 58f * sc

    // Key-value metadata rows
    val rows = buildReceiptRows(data)
    val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = inkMuted
        textSize = 27f * sc
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    }
    val valueTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = inkPrimary
        textSize = 27f * sc
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val maxValWidth = (innerWidth * 0.62f).toInt().coerceAtLeast(100)
    val rowDividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F0F0F4")
        strokeWidth = 1.5f * sc
    }

    rows.forEachIndexed { idx, (label, value) ->
        if (y > cardBottom - 160f * sc) return@forEachIndexed
        val lFm = labelPaint.fontMetrics
        canvas.drawText(label, innerLeft, y - lFm.ascent, labelPaint)

        val isMonoRef = label == "Reference"
        valueTextPaint.typeface = if (isMonoRef) {
            Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        } else {
            Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        valueTextPaint.textSize = if (isMonoRef) 23f * sc else 27f * sc

        val sl = StaticLayout.Builder
            .obtain(value, 0, value.length, valueTextPaint, maxValWidth)
            .setAlignment(Layout.Alignment.ALIGN_OPPOSITE)
            .setMaxLines(2)
            .build()
        canvas.save()
        canvas.translate(innerRight - maxValWidth, y)
        sl.draw(canvas)
        canvas.restore()

        val rowH = maxOf(sl.height.toFloat(), (lFm.descent - lFm.ascent))
        y += rowH + 26f * sc
        if (idx < rows.lastIndex) {
            canvas.drawLine(innerLeft, y, innerRight, y, rowDividerPaint)
            y += 26f * sc
        }
    }

    // Minimalist footer
    val footY = cardBottom - 78f * sc
    val footPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = inkMuted
        textSize = 23f * sc
        textAlign = Paint.Align.CENTER
    }
    canvas.drawText("Verified digital receipt  ·  kruzsocial.xyz", width / 2f, footY, footPaint)
}

fun saveReceiptPng(context: Context, data: KruzReceiptData): Result<String> = runCatching {
    val bmp = Bitmap.createBitmap(1080, 1520, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    drawReceiptOnCanvas(canvas, 1080f, 1520f, data)
    val fileName = "kruz-receipt-${safeReceiptSlug(data.reference)}.png"

    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Kruz Receipts")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("Could not create image file")
            resolver.openOutputStream(uri)?.use { out ->
                check(bmp.compress(Bitmap.CompressFormat.PNG, 100, out)) { "PNG compression failed" }
            } ?: error("Could not open output stream")
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "Saved image to Pictures/Kruz Receipts"
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "Kruz Receipts")
            dir.mkdirs()
            val outFile = File(dir, fileName)
            FileOutputStream(outFile).use { out ->
                check(bmp.compress(Bitmap.CompressFormat.PNG, 100, out)) { "PNG compression failed" }
            }
            "Saved image to Kruz Receipts/$fileName"
        }
    } finally {
        bmp.recycle()
    }
}

fun saveReceiptPdf(context: Context, data: KruzReceiptData): Result<String> = runCatching {
    val pdf = PdfDocument()
    val fileName = "kruz-receipt-${safeReceiptSlug(data.reference)}.pdf"
    try {
        val pageInfo = PdfDocument.PageInfo.Builder(540, 760, 1).create()
        val page = pdf.startPage(pageInfo)
        drawReceiptOnCanvas(page.canvas, 540f, 760f, data)
        pdf.finishPage(page)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Kruz Receipts")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Could not create PDF file")
            resolver.openOutputStream(uri)?.use { out ->
                pdf.writeTo(out)
            } ?: error("Could not open PDF stream")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "Saved PDF to Downloads/Kruz Receipts"
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "Kruz Receipts")
            dir.mkdirs()
            val outFile = File(dir, fileName)
            FileOutputStream(outFile).use { out ->
                pdf.writeTo(out)
            }
            "Saved PDF to Kruz Receipts/$fileName"
        }
    } finally {
        pdf.close()
    }
}

fun shareReceipt(context: Context, data: KruzReceiptData, asPdf: Boolean): Result<Unit> = runCatching {
    val dir = File(context.cacheDir, "receipts").apply { mkdirs() }
    val ext = if (asPdf) "pdf" else "png"
    val mime = if (asPdf) "application/pdf" else "image/png"
    val file = File(dir, "kruz-receipt-${safeReceiptSlug(data.reference)}.$ext")

    if (asPdf) {
        val pdf = PdfDocument()
        try {
            val pageInfo = PdfDocument.PageInfo.Builder(540, 760, 1).create()
            val page = pdf.startPage(pageInfo)
            drawReceiptOnCanvas(page.canvas, 540f, 760f, data)
            pdf.finishPage(page)
            FileOutputStream(file).use { pdf.writeTo(it) }
        } finally {
            pdf.close()
        }
    } else {
        val bmp = Bitmap.createBitmap(1080, 1520, Bitmap.Config.ARGB_8888)
        try {
            drawReceiptOnCanvas(Canvas(bmp), 1080f, 1520f, data)
            FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            bmp.recycle()
        }
    }

    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, "Kruz Pay Receipt · ${formatReceiptNgn(data.amountKobo)}")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(intent, if (asPdf) "Share PDF Receipt" else "Share Receipt Image").apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(chooser)
}
