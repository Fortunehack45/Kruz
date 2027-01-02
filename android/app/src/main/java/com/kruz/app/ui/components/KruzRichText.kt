package com.kruz.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import com.kruz.app.model.CustomEmojiItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.delay
import java.util.concurrent.ConcurrentHashMap

data class KruzMentionUser(
    val name: String,
    val handle: String,
    val initials: String,
    val colorHex: Long,
    @DrawableRes val avatarRes: Int? = null,
    val avatarUrl: String? = null,
    val verified: Boolean = false,
    val isOrg: Boolean = false,
    val isGov: Boolean = false,
    val affiliatedOrg: String? = null,
    val affiliatedOrgAvatarUrl: String? = null,
    val followersCount: Int = 0,
)

private val MENTION_CACHE = ConcurrentHashMap<String, Pair<Long, List<KruzMentionUser>>>()
private const val MENTION_CACHE_TTL_MS = 60_000L

val KRUZ_MENTION_USERS: List<KruzMentionUser> = emptyList()

private val RICH_TOKEN_REGEX = Regex("(^|[\\s(\\[\"'])((https?://[A-Za-z0-9._~:/?#\\[\\]@!$&'()*+,;=%-]+)|([@#])[A-Za-z0-9_]{1,32}|(k/[A-Za-z0-9_-]{2,32}))")
private val TRAILING_MENTION_REGEX = Regex("(?:^|\\s)@([A-Za-z0-9_]*)$")

/** Returns the active trailing `@query` (possibly empty string when just typed `@`) or null. */
fun activeMentionQuery(text: String): String? {
    val match = TRAILING_MENTION_REGEX.find(text) ?: return null
    return match.groupValues.getOrNull(1)
}

/** Cursor-aware `@query` detector inspecting text immediately before `selection.start`. */
fun activeMentionQuery(value: TextFieldValue): String? {
    val cursor = value.selection.start.coerceIn(0, value.text.length)
    return activeMentionQuery(value.text.substring(0, cursor))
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

/** Replaces the `@query` immediately before the cursor with `@handle ` while preserving text after `selection.end`. */
fun TextFieldValue.withInsertedMention(handle: String): TextFieldValue {
    val selStart = selection.start.coerceIn(0, text.length)
    val selEnd = selection.end.coerceIn(selStart, text.length)
    val before = text.substring(0, selStart)
    val after = text.substring(selEnd)
    val replacedBefore = insertMentionHandle(before, handle)
    val trimmedAfter = if (after.startsWith(" ")) after.substring(1) else after
    val next = replacedBefore + trimmedAfter
    return TextFieldValue(text = next, selection = TextRange(replacedBefore.length))
}

/** Highlights `#hashtags`, `@mentions`, URLs, and renders Discord-style custom static/animated emojis inline or jumbo. */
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
    jumboIfEmojiOnly: Boolean = false,
    onMentionClick: ((String) -> Unit)? = null,
    onHashtagClick: ((String) -> Unit)? = null,
    onCommunityClick: ((String) -> Unit)? = null,
    onUrlClick: ((String) -> Unit)? = null,
    onTextClick: (() -> Unit)? = null,
) {
    val p = LocalKruzPalette.current
    val openBrowser = LocalOpenInAppBrowser.current
    val baseColor = color ?: p.inkPrimary
    val emojiMap by KruzCustomEmojiRegistry.byId.collectAsState()
    var inspectedEmoji by remember { mutableStateOf<CustomEmojiItem?>(null) }

    val hasCustomEmoji = remember(text) { CUSTOM_EMOJI_TOKEN_REGEX.containsMatchIn(text) }

    LaunchedEffect(text, hasCustomEmoji) {
        if (hasCustomEmoji) {
            CUSTOM_EMOJI_TOKEN_REGEX.findAll(text).forEach { m ->
                KruzCustomEmojiRegistry.requestMissing(m.groupValues[3])
            }
        }
    }

    inspectedEmoji?.let { target ->
        KruzEmojiInspectorDialog(emoji = target, onDismiss = { inspectedEmoji = null })
    }

    // Jumbo mode for 1-3 emoji-only chat messages
    if (jumboIfEmojiOnly && isEmojiOnlyShortMessage(text)) {
        val parts = remember(text) {
            buildList<Pair<Boolean, String>> {
                var idx = 0
                CUSTOM_EMOJI_TOKEN_REGEX.findAll(text).forEach { m ->
                    val before = text.substring(idx, m.range.first).trim()
                    if (before.isNotEmpty()) add(false to before)
                    add(true to m.groupValues[3])
                    idx = m.range.last + 1
                }
                val tail = text.substring(idx).trim()
                if (tail.isNotEmpty()) add(false to tail)
            }
        }
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            parts.forEach { (isCustom, value) ->
                if (isCustom) {
                    val item = emojiMap[value.lowercase()]
                    if (item != null) {
                        KruzMediaImage(
                            resId = null,
                            url = item.imageUrl,
                            contentDescription = item.shortcode,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(44.dp)
                                .clickable { inspectedEmoji = item },
                        )
                    } else {
                        Box(Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(p.bgSubtle))
                    }
                } else {
                    Text(value, fontSize = 36.sp, lineHeight = 42.sp)
                }
            }
        }
        return
    }

    if (hasCustomEmoji) {
        val inlineContent = remember(emojiMap, text) {
            val map = LinkedHashMap<String, InlineTextContent>()
            CUSTOM_EMOJI_TOKEN_REGEX.findAll(text).forEach { m ->
                val id = m.groupValues[3].lowercase()
                val sc = m.groupValues[2]
                val item = emojiMap[id]
                val key = "ce_$id"
                if (!map.containsKey(key)) {
                    map[key] = InlineTextContent(
                        Placeholder(width = 22.sp, height = 22.sp, placeholderVerticalAlign = PlaceholderVerticalAlign.Center),
                    ) {
                        if (item != null) {
                            KruzMediaImage(
                                resId = null,
                                url = item.imageUrl,
                                contentDescription = ":$sc:",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize().clickable { inspectedEmoji = item },
                            )
                        } else {
                            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(4.dp)).background(p.bgSubtle))
                        }
                    }
                }
            }
            map
        }
        val annotatedEmoji = remember(text, p.brand) {
            buildAnnotatedString {
                var idx = 0
                CUSTOM_EMOJI_TOKEN_REGEX.findAll(text).forEach { m ->
                    if (m.range.first > idx) {
                        val chunk = text.substring(idx, m.range.first)
                        val startOffset = length
                        append(chunk)
                        RICH_TOKEN_REGEX.findAll(chunk).forEach { rm ->
                            val g = rm.groups[2] ?: return@forEach
                            addStyle(
                                SpanStyle(color = p.brand, fontWeight = FontWeight.SemiBold),
                                start = startOffset + g.range.first,
                                end = startOffset + g.range.last + 1,
                            )
                        }
                    }
                    val id = m.groupValues[3].lowercase()
                    appendInlineContent("ce_$id", ":${m.groupValues[2]}:")
                    idx = m.range.last + 1
                }
                if (idx < text.length) {
                    val chunk = text.substring(idx)
                    val startOffset = length
                    append(chunk)
                    RICH_TOKEN_REGEX.findAll(chunk).forEach { rm ->
                        val g = rm.groups[2] ?: return@forEach
                        addStyle(
                            SpanStyle(color = p.brand, fontWeight = FontWeight.SemiBold),
                            start = startOffset + g.range.first,
                            end = startOffset + g.range.last + 1,
                        )
                    }
                }
            }
        }
        Text(
            text = annotatedEmoji,
            inlineContent = inlineContent,
            color = baseColor,
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontWeight = fontWeight,
            maxLines = maxLines,
            overflow = overflow,
            modifier = modifier.then(if (onTextClick != null) Modifier.clickable(onClick = onTextClick) else Modifier),
        )
        return
    }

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

/** Floating X-style live `@mention` autocomplete backed by Supabase `profiles` with 60s TTL cache. */
@Composable
fun KruzMentionSuggestions(
    query: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalKruzPalette.current
    val q = query.trim().lowercase().removePrefix("@")
    var matches by remember { mutableStateOf<List<KruzMentionUser>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }

    LaunchedEffect(q) {
        val now = System.currentTimeMillis()
        val cached = MENTION_CACHE[q]
        if (cached != null && now - cached.first < MENTION_CACHE_TTL_MS) {
            matches = cached.second
            loading = false
            return@LaunchedEffect
        }
        loading = true
        if (q.isNotEmpty()) delay(140)
        val rows = runCatching { KruzSupabaseClient.searchProfiles(q, 10) }.getOrNull()
        val parsed = buildList {
            if (rows != null) {
                for (i in 0 until rows.length()) {
                    val o = rows.optJSONObject(i) ?: continue
                    val handle = KruzSupabaseClient.optClean(o, "handle") ?: continue
                    val name = KruzSupabaseClient.optClean(o, "display_name") ?: handle
                    val tier = (KruzSupabaseClient.optClean(o, "account_tier") ?: "free").lowercase()
                    val shape = (KruzSupabaseClient.optClean(o, "avatar_shape") ?: "circle").lowercase()
                    val isOrg = tier.startsWith("org_")
                    val isGov = tier == "gov" || tier == "gov_school"
                    val verified = tier != "free" && tier.isNotBlank()
                    val initials = name.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { handle.take(2).uppercase().ifBlank { "K" } }
                    add(
                        KruzMentionUser(
                            name = name,
                            handle = handle,
                            initials = initials,
                            colorHex = if (isOrg) 0xFF1F2430L else 0xFF2E323BL,
                            avatarUrl = KruzSupabaseClient.optClean(o, "avatar_url"),
                            verified = verified,
                            isOrg = isOrg && shape == "square" || isOrg,
                            isGov = isGov,
                            affiliatedOrg = KruzSupabaseClient.optClean(o, "affiliated_org"),
                            affiliatedOrgAvatarUrl = KruzSupabaseClient.optClean(o, "affiliated_org_avatar_url"),
                            followersCount = o.optInt("followers_count", 0),
                        ),
                    )
                }
            }
        }
        val ranked = parsed.sortedWith(
            compareBy<KruzMentionUser> {
                val h = it.handle.lowercase()
                val n = it.name.lowercase()
                when {
                    q.isNotEmpty() && h == q -> 0
                    q.isNotEmpty() && h.startsWith(q) -> 1
                    q.isNotEmpty() && n.startsWith(q) -> 2
                    else -> 3
                }
            }
                .thenByDescending { it.verified || it.isOrg }
                .thenByDescending { it.followersCount },
        ).take(6)
        if (rows != null) {
            MENTION_CACHE[q] = System.currentTimeMillis() to ranked
        }
        matches = ranked
        loading = false
    }

    if (!loading && matches.isEmpty()) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(p.sheetBg)
            .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp)),
    ) {
        if (loading && matches.isEmpty()) {
            repeat(2) { idx ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(Modifier.size(38.dp).clip(CircleShape).background(p.bgCard))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.width(120.dp).height(11.dp).clip(RoundedCornerShape(6.dp)).background(p.bgCard))
                        Box(Modifier.width(84.dp).height(9.dp).clip(RoundedCornerShape(5.dp)).background(p.bgCard.copy(alpha = 0.7f)))
                    }
                }
                if (idx == 0) HorizontalDivider(thickness = 0.5.dp, color = p.borderHairline)
            }
        } else {
            LazyColumn(modifier = Modifier.heightIn(max = 240.dp)) {
                items(matches, key = { it.handle }) { user ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(user.handle) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        KruzAvatar(
                            initials = user.initials,
                            colorHex = user.colorHex,
                            drawableRes = user.avatarRes,
                            avatarUrl = user.avatarUrl,
                            size = 38.dp,
                            isSquare = user.isOrg,
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    user.name,
                                    color = p.inkPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (user.verified) {
                                    VerifiedBadge(size = 13.dp, isOrg = user.isOrg, isGov = user.isGov)
                                }
                                if (!user.affiliatedOrg.isNullOrBlank()) {
                                    KruzAffiliateBadge(
                                        orgName = user.affiliatedOrg,
                                        avatarUrl = user.affiliatedOrgAvatarUrl,
                                        size = 13.dp,
                                    )
                                }
                            }
                            Text(
                                "@${user.handle}",
                                color = p.inkMuted,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (user != matches.last()) {
                        HorizontalDivider(thickness = 0.5.dp, color = p.borderHairline)
                    }
                }
            }
        }
    }
}
