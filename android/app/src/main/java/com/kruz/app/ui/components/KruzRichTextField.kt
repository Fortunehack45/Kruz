package com.kruz.app.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.text.style.ImageSpan
import android.text.style.StyleSpan
import android.util.LruCache
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.kruz.app.model.CustomEmojiItem
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

private val RICH_INPUT_HIGHLIGHT_REGEX =
    Regex("(^|[\\s(\\[\"'])((https?://[A-Za-z0-9._~:/?#\\[\\]@!$&'()*+,;=%-]+)|([@#])[A-Za-z0-9_]{1,32}|(k/[A-Za-z0-9_-]{2,32}))")

private val INLINE_EMOJI_OBJECT_CHAR = '\uFFFC'

private val richEmojiHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
}

private val richEmojiByteCache = object : LruCache<String, ByteArray>(4 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ByteArray): Int = value.size.coerceAtLeast(1)
}

private fun emojiDiskCacheFile(ctx: Context, url: String): File {
    val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
        .joinToString("") { "%02x".format(it) }
    val dir = File(ctx.cacheDir, "kruz_inline_emojis").apply { mkdirs() }
    return File(dir, "$digest.bin")
}

private suspend fun fetchEmojiBytes(ctx: Context, url: String): ByteArray? =
    withContext(Dispatchers.IO) {
        richEmojiByteCache.get(url)?.let { return@withContext it }
        runCatching {
            val f = emojiDiskCacheFile(ctx, url)
            if (f.exists() && f.length() > 0L) {
                val b = f.readBytes()
                if (b.isNotEmpty()) {
                    richEmojiByteCache.put(url, b)
                    return@runCatching b
                }
            }
            val req = Request.Builder().url(url).build()
            val bytes = richEmojiHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.bytes()
            }
            if (bytes != null && bytes.isNotEmpty()) {
                runCatching { f.writeBytes(bytes) }
                richEmojiByteCache.put(url, bytes)
            }
            bytes
        }.getOrNull()
    }

private fun decodeInlineEmojiDrawable(ctx: Context, bytes: ByteArray, sizePx: Int): Drawable? {
    if (bytes.isEmpty() || bytes.size > 4 * 1024 * 1024) return null
    val safeSize = sizePx.coerceIn(16, 128)
    return try {
        val drawable: Drawable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val direct = ByteBuffer.allocateDirect(bytes.size)
            direct.put(bytes)
            direct.flip()
            val src = ImageDecoder.createSource(direct)
            ImageDecoder.decodeDrawable(src) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val maxSide = maxOf(info.size.width, info.size.height)
                if (maxSide > safeSize && maxSide > 0) {
                    val scale = safeSize.toFloat() / maxSide.toFloat()
                    decoder.setTargetSize(
                        (info.size.width * scale).toInt().coerceAtLeast(1),
                        (info.size.height * scale).toInt().coerceAtLeast(1),
                    )
                }
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxSide / sample > safeSize) sample *= 2
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return null
            BitmapDrawable(ctx.resources, bmp)
        }
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable
    } catch (_: Throwable) {
        null
    }
}

private class PlaceholderEmojiDrawable(
    private val sizePx: Int,
    private val bgColor: Int,
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
    private val rect = RectF()
    init {
        setBounds(0, 0, sizePx, sizePx)
    }
    override fun draw(canvas: Canvas) {
        rect.set(bounds.left + 1f, bounds.top + 1f, bounds.right - 1f, bounds.bottom - 1f)
        val r = sizePx * 0.25f
        canvas.drawRoundRect(rect, r, r, paint)
    }
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    override fun getIntrinsicWidth(): Int = sizePx
    override fun getIntrinsicHeight(): Int = sizePx
}

private class KruzInlineEmojiSpan(
    val token: String,
    val emojiId: String,
    val shortcode: String,
    drawable: Drawable,
) : ImageSpan(drawable, ALIGN_BOTTOM)

private fun serializeEditableToRaw(cs: CharSequence): String {
    if (cs !is Spanned) return cs.toString()
    val sb = StringBuilder(cs.length + 16)
    var i = 0
    while (i < cs.length) {
        val ch = cs[i]
        if (ch == INLINE_EMOJI_OBJECT_CHAR) {
            val span = cs.getSpans(i, i + 1, KruzInlineEmojiSpan::class.java).firstOrNull()
            if (span != null) {
                sb.append(span.token)
            }
        } else {
            sb.append(ch)
        }
        i++
    }
    return sb.toString()
}

private fun rawOffsetToDisplayOffset(raw: String, rawOffset: Int): Int {
    val clamped = rawOffset.coerceIn(0, raw.length)
    var disp = 0
    var cursor = 0
    for (m in CUSTOM_EMOJI_TOKEN_REGEX.findAll(raw)) {
        if (m.range.first >= clamped) break
        disp += (m.range.first - cursor)
        if (m.range.last + 1 <= clamped) {
            disp += 1
            cursor = m.range.last + 1
        } else {
            // Cursor fell inside a custom emoji token -> snap to just after it
            return disp + 1
        }
    }
    return disp + (clamped - cursor)
}

private fun displayOffsetToRawOffset(cs: CharSequence, dispOffset: Int): Int {
    val clamped = dispOffset.coerceIn(0, cs.length)
    if (cs !is Spanned) return clamped
    var raw = 0
    var i = 0
    while (i < clamped) {
        val ch = cs[i]
        if (ch == INLINE_EMOJI_OBJECT_CHAR) {
            val span = cs.getSpans(i, i + 1, KruzInlineEmojiSpan::class.java).firstOrNull()
            if (span != null) raw += span.token.length
        } else {
            raw += 1
        }
        i++
    }
    return raw
}

private fun buildRichSpannable(
    ctx: Context,
    raw: String,
    emojiMap: Map<String, CustomEmojiItem>,
    sizePx: Int,
    brandColor: Int,
    placeholderBg: Int,
    editText: EditText,
): SpannableStringBuilder {
    val ssb = SpannableStringBuilder()
    var cursor = 0
    for (m in CUSTOM_EMOJI_TOKEN_REGEX.findAll(raw)) {
        if (m.range.first > cursor) {
            ssb.append(raw.substring(cursor, m.range.first))
        }
        val token = m.value
        val shortcode = m.groupValues[2]
        val emojiId = m.groupValues[3].lowercase()
        val item = emojiMap[emojiId]
        val cachedBytes = item?.imageUrl?.let { richEmojiByteCache.get(it) }
        val drawable: Drawable = if (cachedBytes != null) {
            decodeInlineEmojiDrawable(ctx, cachedBytes, sizePx)
                ?: PlaceholderEmojiDrawable(sizePx, placeholderBg)
        } else {
            PlaceholderEmojiDrawable(sizePx, placeholderBg)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && drawable is AnimatedImageDrawable) {
            val weakEt = java.lang.ref.WeakReference(editText)
            drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
            drawable.callback = object : Drawable.Callback {
                override fun invalidateDrawable(who: Drawable) { weakEt.get()?.postInvalidate() }
                override fun scheduleDrawable(who: Drawable, what: Runnable, `when`: Long) {
                    weakEt.get()?.postDelayed(what, (`when` - android.os.SystemClock.uptimeMillis()).coerceAtLeast(0L))
                }
                override fun unscheduleDrawable(who: Drawable, what: Runnable) { weakEt.get()?.removeCallbacks(what) }
            }
            if (editText.isAttachedToWindow) {
                runCatching { drawable.start() }
            }
        }
        val spanStart = ssb.length
        ssb.append(INLINE_EMOJI_OBJECT_CHAR)
        ssb.setSpan(
            KruzInlineEmojiSpan(token, emojiId, shortcode, drawable),
            spanStart,
            spanStart + 1,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
        cursor = m.range.last + 1
    }
    if (cursor < raw.length) {
        ssb.append(raw.substring(cursor))
    }

    // Highlight @mentions, #hashtags, k/communities, and URLs in Kruz brand color
    val plain = ssb.toString()
    RICH_INPUT_HIGHLIGHT_REGEX.findAll(plain).forEach { rm ->
        val g = rm.groups[2] ?: return@forEach
        ssb.setSpan(ForegroundColorSpan(brandColor), g.range.first, g.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        ssb.setSpan(StyleSpan(Typeface.BOLD), g.range.first, g.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    return ssb
}

private fun stopAnimatedEmojiSpans(ed: CharSequence?) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && ed is Spanned) {
        ed.getSpans(0, ed.length, KruzInlineEmojiSpan::class.java).forEach { sp ->
            val d = sp.drawable
            if (d is AnimatedImageDrawable) {
                runCatching {
                    d.stop()
                    d.callback = null
                }
            }
        }
    }
}

private fun applyHighlightSpansInPlace(editable: Editable, brandColor: Int) {
    // Skip span mutation if IME is actively composing to prevent Gboard/IME TextWatcher ANR loops
    if (android.view.inputmethod.BaseInputConnection.getComposingSpanStart(editable) >= 0) return
    val plain = editable.toString()
    val hasTokens = plain.contains('@') || plain.contains('#') || plain.contains("k/") || plain.contains("http")
    val existingFg = editable.getSpans(0, editable.length, ForegroundColorSpan::class.java)
    val existingStyle = editable.getSpans(0, editable.length, StyleSpan::class.java)
    if (!hasTokens && existingFg.isEmpty() && existingStyle.isEmpty()) return
    existingFg.forEach { editable.removeSpan(it) }
    existingStyle.forEach { editable.removeSpan(it) }
    if (!hasTokens) return
    RICH_INPUT_HIGHLIGHT_REGEX.findAll(plain).forEach { rm ->
        val g = rm.groups[2] ?: return@forEach
        editable.setSpan(ForegroundColorSpan(brandColor), g.range.first, g.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        editable.setSpan(StyleSpan(Typeface.BOLD), g.range.first, g.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
}

private class RichTextFieldTag(
    var isSyncing: Boolean = false,
    var lastRaw: String = "",
    var lastEmojiVersion: Int = -1,
    var lastTextColor: Int = 0,
    var lastPlaceholderColor: Int = 0,
    var lastBrandColor: Int = 0,
    var lastHint: String = "",
    var lastFontSizeSp: Float = 0f,
)

/**
 * Native EditText wrapper backed by ImageSpan / AnimatedImageDrawable so custom emoji tokens
 * (`<a:name:uuid>`) ALWAYS render directly as inline static/animated emoji images inside text inputs
 * and NEVER display raw markup while typing, pasting, or editing.
 */
@Composable
fun KruzRichTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    textStyle: TextStyle = TextStyle(fontSize = 15.sp),
    placeholderColor: Color? = null,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else 6,
    minLines: Int = 1,
    maxLength: Int? = null,
    onFocusChanged: ((Boolean) -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val p = LocalKruzPalette.current
    val emojiMap by KruzCustomEmojiRegistry.byId.collectAsState()
    var emojiDecodeVersion by remember { mutableIntStateOf(0) }

    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestTextColor = (if (textStyle.color != Color.Unspecified) textStyle.color else p.inkPrimary).toArgb()
    val latestPlaceholderColor = (placeholderColor ?: p.inkMuted).toArgb()
    val latestBrandColor = p.brand.toArgb()
    val latestPlaceholderBg = p.bgSubtle.toArgb()
    val fontSizeSp = if (textStyle.fontSize.value > 0f) textStyle.fontSize.value else 15f
    val emojiSizePx = remember(fontSizeSp, ctx) {
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, fontSizeSp * 1.24f, ctx.resources.displayMetrics)
            .toInt().coerceAtLeast(24)
    }

    // Request any missing emoji metadata and pre-decode image bytes into RAM so EditText swaps them live
    LaunchedEffect(value.text, emojiMap) {
        if (!value.text.contains('<')) return@LaunchedEffect
        val ids = CUSTOM_EMOJI_TOKEN_REGEX.findAll(value.text).map { it.groupValues[3].lowercase() }.distinct().toList()
        var newlyDecoded = false
        for (id in ids) {
            val item = emojiMap[id]
            if (item == null) {
                KruzCustomEmojiRegistry.requestMissing(id)
            } else if (richEmojiByteCache.get(item.imageUrl) == null) {
                val bytes = fetchEmojiBytes(ctx, item.imageUrl)
                if (bytes != null) newlyDecoded = true
            }
        }
        if (newlyDecoded) emojiDecodeVersion += 1
    }

    val appliedMod = if (onFocusChanged != null) {
        modifier.onFocusChanged { onFocusChanged(it.isFocused) }
    } else modifier

    AndroidView(
        modifier = appliedMod,
        factory = { viewCtx ->
            val et = EditText(viewCtx)
            et.layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            et.background = null
            et.setPadding(0, 0, 0, 0)
            et.includeFontPadding = false
            et.gravity = if (singleLine) Gravity.CENTER_VERTICAL else (Gravity.TOP or Gravity.START)
            et.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSizeSp)
            et.setTextColor(latestTextColor)
            et.setHintTextColor(latestPlaceholderColor)
            et.hint = placeholder
            et.isSingleLine = singleLine
            et.maxLines = if (singleLine) 1 else maxLines
            et.minLines = minLines
            et.inputType = if (singleLine) {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            } else {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            }
            et.imeOptions = if (singleLine) EditorInfo.IME_ACTION_DONE else EditorInfo.IME_FLAG_NO_EXTRACT_UI
            if (maxLength != null && maxLength > 0) {
                et.filters = arrayOf(InputFilter.LengthFilter(maxLength))
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                et.textCursorDrawable?.setTint(latestBrandColor)
            }

            val tag = RichTextFieldTag(
                isSyncing = false,
                lastRaw = value.text,
                lastEmojiVersion = emojiDecodeVersion,
                lastTextColor = latestTextColor,
                lastPlaceholderColor = latestPlaceholderColor,
                lastBrandColor = latestBrandColor,
                lastHint = placeholder,
                lastFontSizeSp = fontSizeSp,
            )
            et.tag = tag

            tag.isSyncing = true
            val initialSsb = buildRichSpannable(
                viewCtx, value.text, emojiMap, emojiSizePx, latestBrandColor, latestPlaceholderBg, et,
            )
            et.setText(initialSsb)
            val sStart = rawOffsetToDisplayOffset(value.text, value.selection.start).coerceIn(0, et.text.length)
            val sEnd = rawOffsetToDisplayOffset(value.text, value.selection.end).coerceIn(0, et.text.length)
            runCatching { et.setSelection(sStart, sEnd) }
            tag.isSyncing = false

            et.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    val t = et.tag as? RichTextFieldTag ?: return
                    if (t.isSyncing || s == null) return
                    t.isSyncing = true
                    runCatching { applyHighlightSpansInPlace(s, t.lastBrandColor) }
                    val rawOut = serializeEditableToRaw(s)
                    val selStart = displayOffsetToRawOffset(s, et.selectionStart)
                    val selEnd = displayOffsetToRawOffset(s, et.selectionEnd)
                    t.lastRaw = rawOut
                    t.isSyncing = false
                    latestOnValueChange(TextFieldValue(rawOut, TextRange(selStart, selEnd)))
                }
            })

            et
        },
        update = { et ->
            val t = et.tag as? RichTextFieldTag ?: return@AndroidView
            if (t.lastTextColor != latestTextColor) {
                t.lastTextColor = latestTextColor
                et.setTextColor(latestTextColor)
            }
            if (t.lastPlaceholderColor != latestPlaceholderColor) {
                t.lastPlaceholderColor = latestPlaceholderColor
                et.setHintTextColor(latestPlaceholderColor)
            }
            if (t.lastHint != placeholder) {
                t.lastHint = placeholder
                et.hint = placeholder
            }
            if (t.lastBrandColor != latestBrandColor) {
                t.lastBrandColor = latestBrandColor
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    et.textCursorDrawable?.setTint(latestBrandColor)
                }
            }
            if (t.lastFontSizeSp != fontSizeSp) {
                t.lastFontSizeSp = fontSizeSp
                et.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSizeSp)
            }
            if (et.maxLines != (if (singleLine) 1 else maxLines)) {
                et.maxLines = if (singleLine) 1 else maxLines
            }

            val rawChanged = value.text != t.lastRaw
            val emojiUpdated = emojiDecodeVersion != t.lastEmojiVersion
            if (rawChanged || emojiUpdated) {
                t.isSyncing = true
                stopAnimatedEmojiSpans(et.text)
                val prevDispStart = et.selectionStart.coerceAtLeast(0)
                val prevDispEnd = et.selectionEnd.coerceAtLeast(0)
                val ssb = buildRichSpannable(
                    ctx, value.text, emojiMap, emojiSizePx, latestBrandColor, latestPlaceholderBg, et,
                )
                et.setText(ssb)
                t.lastRaw = value.text
                t.lastEmojiVersion = emojiDecodeVersion
                val targetStart = if (rawChanged) {
                    rawOffsetToDisplayOffset(value.text, value.selection.start).coerceIn(0, et.text.length)
                } else {
                    prevDispStart.coerceIn(0, et.text.length)
                }
                val targetEnd = if (rawChanged) {
                    rawOffsetToDisplayOffset(value.text, value.selection.end).coerceIn(0, et.text.length)
                } else {
                    prevDispEnd.coerceIn(0, et.text.length)
                }
                runCatching { et.setSelection(targetStart, targetEnd) }
                t.isSyncing = false
            }
        },
        onRelease = { et ->
            stopAnimatedEmojiSpans(et.text)
        },
    )
}

@Composable
fun KruzRichTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    textStyle: TextStyle = TextStyle(fontSize = 15.sp),
    placeholderColor: Color? = null,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else 6,
    minLines: Int = 1,
    maxLength: Int? = null,
    onFocusChanged: ((Boolean) -> Unit)? = null,
) {
    val tfv = remember(value) { TextFieldValue(value, TextRange(value.length)) }
    KruzRichTextField(
        value = tfv,
        onValueChange = { onValueChange(it.text) },
        modifier = modifier,
        placeholder = placeholder,
        textStyle = textStyle,
        placeholderColor = placeholderColor,
        singleLine = singleLine,
        maxLines = maxLines,
        minLines = minLines,
        maxLength = maxLength,
        onFocusChanged = onFocusChanged,
    )
}
