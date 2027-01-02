package com.kruz.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.kruz.app.model.CustomEmojiItem
import com.kruz.app.ui.theme.LocalKruzPalette

private val RICH_INPUT_HIGHLIGHT_REGEX =
    Regex("(^|[\\s(\\[\"'])((https?://[A-Za-z0-9._~:/?#\\[\\]@!$&'()*+,;=%-]+)|([@#])[A-Za-z0-9_]{1,32}|(k/[A-Za-z0-9_-]{2,32}))")

private const val INLINE_EMOJI_PLACEHOLDER_CHAR = '\u3000'

private fun AnnotatedString.Builder.appendHighlightedChunk(
    chunk: String,
    brandColor: Color,
) {
    val startOffset = length
    append(chunk)
    RICH_INPUT_HIGHLIGHT_REGEX.findAll(chunk).forEach { match ->
        val group = match.groups[2] ?: return@forEach
        addStyle(
            style = SpanStyle(
                color = brandColor,
                fontWeight = FontWeight.SemiBold,
            ),
            start = startOffset + group.range.first,
            end = startOffset + group.range.last + 1,
        )
    }
}

private fun buildHighlightedAnnotated(
    raw: String,
    brandColor: Color,
): AnnotatedString = buildAnnotatedString {
    appendHighlightedChunk(raw, brandColor)
}

/**
 * Deletes whole `<a?:shortcode:uuid>` tokens whenever a user backspaces or cuts into any part
 * of a custom emoji token, preventing raw markup from ever leaking into the composer.
 */
internal fun cleanPartialCustomEmojiDeletion(
    prev: TextFieldValue,
    next: TextFieldValue,
): TextFieldValue {
    val prevText = prev.text
    val nextText = next.text
    if (!prevText.contains('<') || nextText.length >= prevText.length) {
        return next
    }
    var pref = 0
    val maxPref = minOf(prevText.length, nextText.length)
    while (pref < maxPref && prevText[pref] == nextText[pref]) {
        pref++
    }
    var suff = 0
    val maxSuff = nextText.length - pref
    while (suff < maxSuff && prevText[prevText.length - 1 - suff] == nextText[nextText.length - 1 - suff]) {
        suff++
    }
    val delStart = pref
    val delEnd = prevText.length - suff
    if (delEnd <= delStart) return next

    var expandedStart = delStart
    var expandedEnd = delEnd
    var touched = false
    for (match in CUSTOM_EMOJI_TOKEN_REGEX.findAll(prevText)) {
        val mStart = match.range.first
        val mEnd = match.range.last + 1
        if (mStart < delEnd && mEnd > delStart) {
            touched = true
            if (mStart < expandedStart) expandedStart = mStart
            if (mEnd > expandedEnd) expandedEnd = mEnd
        }
    }
    if (!touched) return next
    val cleaned = prevText.removeRange(expandedStart, expandedEnd)
    return TextFieldValue(
        text = cleaned,
        selection = TextRange(expandedStart.coerceIn(0, cleaned.length)),
    )
}

/**
 * Pure Compose VisualTransformation that highlights `@mentions`, `#hashtags`, `k/` squads,
 * and URLs, and collapses `<a?:shortcode:uuid>` tokens to a single full-width ideographic space
 * with exact clamped bidirectional offset mapping.
 */
internal class KruzRichInputVisualTransformation(
    private val brandColor: Color,
) : VisualTransformation {

    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        if (!raw.contains('<')) {
            return TransformedText(buildHighlightedAnnotated(raw, brandColor), OffsetMapping.Identity)
        }
        val matches = CUSTOM_EMOJI_TOKEN_REGEX.findAll(raw).toList()
        if (matches.isEmpty()) {
            return TransformedText(buildHighlightedAnnotated(raw, brandColor), OffsetMapping.Identity)
        }

        val rawLen = raw.length
        val rawToDisp = IntArray(rawLen + 1)
        val dispToRawList = ArrayList<Int>(rawLen + 1)

        val annotated = buildAnnotatedString {
            var rawIdx = 0
            var dispIdx = 0
            for (match in matches) {
                val tokStart = match.range.first
                val tokEnd = match.range.last + 1
                if (tokStart < rawIdx) continue
                if (tokStart > rawIdx) {
                    val chunk = raw.substring(rawIdx, tokStart)
                    appendHighlightedChunk(chunk, brandColor)
                    for (i in rawIdx until tokStart) {
                        rawToDisp[i] = dispIdx
                        dispToRawList.add(i)
                        dispIdx++
                    }
                }
                append(INLINE_EMOJI_PLACEHOLDER_CHAR)
                rawToDisp[tokStart] = dispIdx
                for (i in (tokStart + 1) until tokEnd) {
                    rawToDisp[i] = dispIdx + 1
                }
                dispToRawList.add(tokStart)
                dispIdx++
                rawIdx = tokEnd
            }
            if (rawIdx < rawLen) {
                val chunk = raw.substring(rawIdx)
                appendHighlightedChunk(chunk, brandColor)
                for (i in rawIdx until rawLen) {
                    rawToDisp[i] = dispIdx
                    dispToRawList.add(i)
                    dispIdx++
                }
            }
            rawToDisp[rawLen] = dispIdx
            dispToRawList.add(rawLen)
        }

        val dispLen = annotated.length
        val dispToRaw = IntArray(dispLen + 1) { idx ->
            dispToRawList.getOrElse(idx) { rawLen }.coerceIn(0, rawLen)
        }

        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int =
                rawToDisp[offset.coerceIn(0, rawLen)].coerceIn(0, dispLen)

            override fun transformedToOriginal(offset: Int): Int =
                dispToRaw[offset.coerceIn(0, dispLen)].coerceIn(0, rawLen)
        }
        return TransformedText(annotated, mapping)
    }

    override fun equals(other: Any?): Boolean =
        other is KruzRichInputVisualTransformation && other.brandColor == brandColor

    override fun hashCode(): Int = brandColor.hashCode()
}

private fun buildInlineEmojiOverlayAnnotated(
    raw: String,
    matches: List<MatchResult>,
    brandColor: Color,
): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    for (match in matches) {
        val mStart = match.range.first
        val mEnd = match.range.last + 1
        if (mStart < cursor) continue
        if (mStart > cursor) {
            appendHighlightedChunk(raw.substring(cursor, mStart), brandColor)
        }
        val key = "ce_${match.groupValues[3].lowercase()}"
        appendInlineContent(key, INLINE_EMOJI_PLACEHOLDER_CHAR.toString())
        cursor = mEnd
    }
    if (cursor < raw.length) {
        appendHighlightedChunk(raw.substring(cursor), brandColor)
    }
}

/**
 * Pure Jetpack Compose text input supporting brand-colored `@mentions`, `#hashtags`, `k/` squads,
 * URLs, and inline static/animated custom emoji rendering (`<a?:name:uuid>`) with zero `AndroidView`,
 * zero `EditText`, and zero synchronous `TextWatcher` re-entry.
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
    val p = LocalKruzPalette.current
    val emojiMatches = remember(value.text) {
        if (value.text.contains('<')) CUSTOM_EMOJI_TOKEN_REGEX.findAll(value.text).toList() else emptyList()
    }
    val hasCustomEmojis = emojiMatches.isNotEmpty()
    val emojiMap by KruzCustomEmojiRegistry.byId.collectAsState()

    LaunchedEffect(hasCustomEmojis, emojiMatches, emojiMap) {
        if (!hasCustomEmojis) return@LaunchedEffect
        val ids = emojiMatches.map { it.groupValues[3].lowercase() }.distinct()
        for (id in ids) {
            if (emojiMap[id] == null) {
                KruzCustomEmojiRegistry.requestMissing(id)
            }
        }
    }

    val effectiveTextColor = if (textStyle.color != Color.Unspecified) textStyle.color else p.inkPrimary
    val effectiveStyle = remember(textStyle, effectiveTextColor) {
        textStyle.copy(color = effectiveTextColor)
    }
    val fieldStyle = remember(effectiveStyle, hasCustomEmojis) {
        if (hasCustomEmojis) effectiveStyle.copy(color = Color.Transparent) else effectiveStyle
    }
    val resolvedPlaceholderColor = placeholderColor ?: p.inkMuted
    val resolvedMaxLines = if (singleLine) 1 else maxLines
    val resolvedMinLines = if (singleLine) 1 else minLines
    val visualTransformation = remember(p.brand) { KruzRichInputVisualTransformation(p.brand) }

    val overlayAnnotated = remember(value.text, emojiMatches, p.brand) {
        if (emojiMatches.isEmpty()) null else buildInlineEmojiOverlayAnnotated(value.text, emojiMatches, p.brand)
    }
    val inlineContent: Map<String, InlineTextContent> = remember(emojiMatches, emojiMap, p.bgSubtle) {
        if (emojiMatches.isEmpty()) {
            emptyMap()
        } else {
            val map = LinkedHashMap<String, InlineTextContent>(emojiMatches.size)
            for (match in emojiMatches) {
                val id = match.groupValues[3].lowercase()
                val key = "ce_$id"
                if (map.containsKey(key)) continue
                val item: CustomEmojiItem? = emojiMap[id]
                map[key] = InlineTextContent(
                    placeholder = Placeholder(
                        width = 1.0.em,
                        height = 1.15.em,
                        placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
                    ),
                ) {
                    if (item != null && item.imageUrl.isNotBlank()) {
                        KruzMediaImage(
                            resId = null,
                            url = item.imageUrl,
                            contentDescription = item.shortcode,
                            contentScale = ContentScale.Fit,
                            maxDecodeDim = 128,
                            showPlaceholderBackground = false,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(4.dp))
                                .background(p.bgSubtle),
                        )
                    }
                }
            }
            map
        }
    }

    val appliedMod = if (onFocusChanged != null) {
        modifier.onFocusChanged { onFocusChanged(it.isFocused) }
    } else {
        modifier
    }

    BasicTextField(
        value = value,
        onValueChange = { rawNext ->
            val cleaned = cleanPartialCustomEmojiDeletion(value, rawNext)
            val clamped = if (maxLength != null && maxLength > 0 && cleaned.text.length > maxLength) {
                val trimmed = cleaned.text.take(maxLength)
                TextFieldValue(
                    text = trimmed,
                    selection = TextRange(
                        cleaned.selection.start.coerceIn(0, trimmed.length),
                        cleaned.selection.end.coerceIn(0, trimmed.length),
                    ),
                )
            } else {
                cleaned
            }
            onValueChange(clamped)
        },
        modifier = appliedMod,
        singleLine = singleLine,
        maxLines = resolvedMaxLines,
        minLines = resolvedMinLines,
        textStyle = fieldStyle,
        cursorBrush = SolidColor(p.brand),
        visualTransformation = visualTransformation,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = if (singleLine) ImeAction.Done else ImeAction.Default,
        ),
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart,
            ) {
                if (value.text.isEmpty() && placeholder.isNotEmpty()) {
                    Text(
                        text = placeholder,
                        style = effectiveStyle.copy(color = resolvedPlaceholderColor),
                        maxLines = resolvedMaxLines,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (hasCustomEmojis && overlayAnnotated != null) {
                    Text(
                        text = overlayAnnotated,
                        inlineContent = inlineContent,
                        style = effectiveStyle,
                        softWrap = !singleLine,
                        maxLines = resolvedMaxLines,
                        minLines = resolvedMinLines,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                innerTextField()
            }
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
    var tfvState by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val syncedTfv = if (tfvState.text == value) tfvState else TextFieldValue(value, TextRange(value.length))
    KruzRichTextField(
        value = syncedTfv,
        onValueChange = { next ->
            tfvState = next
            if (next.text != value) {
                onValueChange(next.text)
            }
        },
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
