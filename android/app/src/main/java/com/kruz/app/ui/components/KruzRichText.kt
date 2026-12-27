package com.kruz.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.R
import com.kruz.app.ui.theme.LocalKruzPalette

data class KruzMentionUser(
    val name: String,
    val handle: String,
    val initials: String,
    val colorHex: Long,
    @DrawableRes val avatarRes: Int? = null,
    val verified: Boolean = false,
    val isOrg: Boolean = false,
)

val KRUZ_MENTION_USERS: List<KruzMentionUser> = emptyList()

private val RICH_TOKEN_REGEX = Regex("(^|[\\s(\\[\"'])((https?://[A-Za-z0-9._~:/?#\\[\\]@!$&'()*+,;=%-]+)|([@#])[A-Za-z0-9_]{1,32}|(k/[A-Za-z0-9_-]{2,32}))")
private val TRAILING_MENTION_REGEX = Regex("(?:^|\\s)@([A-Za-z0-9_]*)$")

/** Returns the active trailing `@query` (possibly empty string when just typed `@`) or null. */
fun activeMentionQuery(text: String): String? {
    val match = TRAILING_MENTION_REGEX.find(text) ?: return null
    return match.groupValues.getOrNull(1)
}

/** Replaces the trailing `@query` with `@handle ` (trailing space). */
fun insertMentionHandle(text: String, handle: String): String {
    val match = TRAILING_MENTION_REGEX.find(text) ?: return "$text@$handle "
    val startIdx = match.range.first
    val prefix = if (startIdx == 0 && !text.startsWith("@")) "" else text.substring(0, startIdx)
    val leadingSpace = if (match.value.startsWith(" ") || match.value.startsWith("\n")) match.value.first().toString() else ""
    return "$prefix$leadingSpace@$handle "
}

/** Builds a [TextFieldValue] with the cursor positioned at the end of [text]. */
fun textFieldValueAtEnd(text: String): TextFieldValue =
    TextFieldValue(text = text, selection = TextRange(text.length))

/** Inserts [addition] at the current selection/cursor and advances the cursor right after it. */
fun TextFieldValue.insertAtCursor(addition: String, autoLeadingSpace: Boolean = false): TextFieldValue {
    val start = selection.min.coerceIn(0, text.length)
    val end = selection.max.coerceIn(0, text.length)
    val before = text.substring(0, start)
    val after = text.substring(end)
    val needsSpace = autoLeadingSpace && before.isNotEmpty() && !before.last().isWhitespace()
    val ins = if (needsSpace) " $addition" else addition
    val next = before + ins + after
    val cursor = before.length + ins.length
    return TextFieldValue(text = next, selection = TextRange(cursor))
}

/** Replaces the trailing `@query` with `@handle ` and places the cursor at the end of the text. */
fun TextFieldValue.withInsertedMention(handle: String): TextFieldValue {
    val next = insertMentionHandle(text, handle)
    return TextFieldValue(text = next, selection = TextRange(next.length))
}

/** Highlights `#hashtags` and `@mentions` in Kruz orange (`p.brand`) with click callbacks. */
@Suppress("DEPRECATION")
@Composable
fun KruzRichText(
    text: String,
    color: Color? = null,
    fontSize: TextUnit = 15.sp,
    lineHeight: TextUnit = 22.sp,
    fontWeight: FontWeight = FontWeight.Normal,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    modifier: Modifier = Modifier,
    onMentionClick: ((String) -> Unit)? = null,
    onHashtagClick: ((String) -> Unit)? = null,
    onCommunityClick: ((String) -> Unit)? = null,
    onUrlClick: ((String) -> Unit)? = null,
    onTextClick: (() -> Unit)? = null,
) {
    val p = LocalKruzPalette.current
    val openBrowser = LocalOpenInAppBrowser.current
    val baseColor = color ?: p.inkPrimary
    val annotated = remember(text, p.brand) {
        buildAnnotatedString {
            append(text)
            RICH_TOKEN_REGEX.findAll(text).forEach { match ->
                val group = match.groups[2] ?: return@forEach
                val token = group.value
                val start = group.range.first
                val end = group.range.last + 1
                addStyle(
                    style = SpanStyle(
                        color = p.brand,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    start = start,
                    end = end,
                )
                if (token.startsWith("http://", ignoreCase = true) || token.startsWith("https://", ignoreCase = true)) {
                    addStringAnnotation("URL", token, start, end)
                } else if (token.startsWith("@")) {
                    addStringAnnotation("MENTION", token.drop(1), start, end)
                } else if (token.startsWith("#")) {
                    addStringAnnotation("HASHTAG", token.drop(1), start, end)
                } else if (token.startsWith("k/", ignoreCase = true)) {
                    addStringAnnotation("COMMUNITY", token.lowercase(), start, end)
                }
            }
        }
    }

    val hasLinks = annotated.getStringAnnotations("URL", 0, annotated.length).isNotEmpty()
    if (onMentionClick == null && onHashtagClick == null && onCommunityClick == null && onUrlClick == null && onTextClick == null && !hasLinks) {
        Text(
            text = annotated,
            color = baseColor,
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontWeight = fontWeight,
            maxLines = maxLines,
            overflow = overflow,
            modifier = modifier,
        )
    } else {
        ClickableText(
            text = annotated,
            style = TextStyle(
                color = baseColor,
                fontSize = fontSize,
                lineHeight = lineHeight,
                fontWeight = fontWeight,
            ),
            maxLines = maxLines,
            overflow = overflow,
            modifier = modifier,
            onClick = { offset ->
                annotated.getStringAnnotations("URL", offset, offset).firstOrNull()?.let {
                    if (onUrlClick != null) onUrlClick(it.item) else openBrowser(it.item)
                    return@ClickableText
                }
                annotated.getStringAnnotations("MENTION", offset, offset).firstOrNull()?.let {
                    onMentionClick?.invoke(it.item)
                    return@ClickableText
                }
                annotated.getStringAnnotations("COMMUNITY", offset, offset).firstOrNull()?.let {
                    onCommunityClick?.invoke(it.item)
                    return@ClickableText
                }
                annotated.getStringAnnotations("HASHTAG", offset, offset).firstOrNull()?.let {
                    onHashtagClick?.invoke(it.item)
                    return@ClickableText
                }
                onTextClick?.invoke()
            },
        )
    }
}

/** Floating `@mention` autocomplete list rendered cleanly above Compose & comment inputs. */
@Composable
fun KruzMentionSuggestions(
    query: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalKruzPalette.current
    val q = query.trim().lowercase()
    val matches = KRUZ_MENTION_USERS.filter {
        q.isEmpty() || it.handle.lowercase().contains(q) || it.name.lowercase().contains(q)
    }.take(4)
    if (matches.isEmpty()) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(p.sheetBg)
            .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp)),
    ) {
        LazyColumn(modifier = Modifier.heightIn(max = 200.dp)) {
            items(matches, key = { it.handle }) { user ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(user.handle) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    KruzAvatar(user.initials, user.colorHex, user.avatarRes, size = 34.dp, isSquare = user.isOrg)
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(user.name, color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            if (user.verified) VerifiedBadge(size = 12.dp, isOrg = user.isOrg)
                        }
                        Text("@${user.handle}", color = p.brand, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
                if (user != matches.last()) {
                    HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                }
            }
        }
    }
}
