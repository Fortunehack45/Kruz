package com.kruz.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.ui.theme.LocalKruzPalette
import org.json.JSONObject
import java.net.URI

data class KruzLinkPreview(
    val url: String,
    val siteName: String = "",
    val title: String = "",
    val description: String = "",
    val image: String = "",
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("url", url)
        if (siteName.isNotBlank()) put("siteName", siteName)
        if (title.isNotBlank()) put("title", title)
        if (description.isNotBlank()) put("description", description)
        if (image.isNotBlank()) put("image", image)
    }

    companion object {
        fun fromJson(obj: JSONObject?): KruzLinkPreview? {
            obj ?: return null
            val url = obj.optString("url").trim()
            if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return null
            val img = obj.optString("image").trim()
            return KruzLinkPreview(
                url = url,
                siteName = obj.optString("siteName").ifBlank { obj.optString("site_name") }.trim(),
                title = obj.optString("title").trim(),
                description = obj.optString("description").trim(),
                image = if (img.startsWith("http://", true) || img.startsWith("https://", true)) img else "",
            )
        }
    }
}

private val KRUZ_URL_REGEX = Regex("""\b((?:https?://|www\.)[^\s<>()"']+)""", RegexOption.IGNORE_CASE)

fun kruzExtractFirstUrl(text: String): String? {
    val match = KRUZ_URL_REGEX.find(text) ?: return null
    var raw = match.groupValues[1].trimEnd('.', ',', '!', '?', ';', ':', ')', ']')
    if (!raw.startsWith("http://", true) && !raw.startsWith("https://", true)) {
        raw = "https://$raw"
    }
    return runCatching {
        val uri = URI(raw)
        val scheme = uri.scheme?.lowercase()
        val host = uri.host ?: return null
        if ((scheme == "http" || scheme == "https") && host.contains('.')) raw else null
    }.getOrNull()
}

fun kruzShouldAutoFetchPreview(url: String): Boolean =
    runCatching {
        val host = URI(url).host?.lowercase() ?: return false
        !host.endsWith("kruzsocial.xyz")
    }.getOrDefault(false)

/**
 * Rich X-style link preview card for Compose, Edit, Post Card, and Expanded Post.
 * Pass `onRemove` in Compose/Edit to show the dismiss (X) button before posting.
 */
@Composable
fun KruzLinkPreviewCard(
    preview: KruzLinkPreview,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onRemove: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val p = LocalKruzPalette.current
    val openInAppBrowser = LocalOpenInAppBrowser.current
    val host = runCatching { URI(preview.url).host?.removePrefix("www.") }.getOrNull()
        ?.takeIf { it.isNotBlank() }
        ?: preview.siteName.ifBlank { preview.url }

    val clickAction = onClick ?: { openInAppBrowser(preview.url) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(p.bgSubtle)
            .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
            .clickable(enabled = onRemove == null, onClick = clickAction),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (preview.image.isNotBlank()) {
                KruzMediaImage(
                    resId = null,
                    url = preview.image,
                    contentDescription = preview.title.ifBlank { host },
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (compact) 136.dp else 188.dp)
                        .background(p.bgCard),
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = if (compact) 8.dp else 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        KruzIcons.Globe,
                        contentDescription = null,
                        tint = p.inkMuted,
                        modifier = Modifier.size(12.dp),
                    )
                    Text(
                        preview.siteName.ifBlank { host },
                        color = p.inkMuted,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (preview.title.isNotBlank()) {
                    Text(
                        preview.title,
                        color = p.inkPrimary,
                        fontSize = if (compact) 13.5.sp else 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 18.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!compact && preview.description.isNotBlank()) {
                    Text(
                        preview.description,
                        color = p.inkSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (onRemove != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(0xC70C0C0E))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    KruzIcons.XBold,
                    contentDescription = "Remove link preview",
                    tint = Color.White,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}
