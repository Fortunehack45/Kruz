package com.kruz.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.ui.theme.LocalKruzPalette

enum class PostTombstoneReason(val message: String) {
    DELETED_AUTHOR("This post was deleted by the post author."),
    DELETED_MODERATOR("This post is unavailable because it violated the Kruz Rules."),
    AUTHOR_SUSPENDED("This post is from a suspended account."),
    UNAVAILABLE("This post is unavailable."),
    NOT_FOUND("Hmm... this post doesn't exist.");

    companion object {
        fun fromServer(raw: String?): PostTombstoneReason = when (raw?.trim()?.lowercase()) {
            "author", "deleted_author" -> DELETED_AUTHOR
            "moderator", "deleted_moderator" -> DELETED_MODERATOR
            "suspended", "author_suspended" -> AUTHOR_SUSPENDED
            "not_found" -> NOT_FOUND
            else -> UNAVAILABLE
        }
    }
}

/**
 * Compact matte inline tombstone card used inside quote boxes, thread rails,
 * chat shared-post bubbles, and story post stickers (non-clickable, X-style in Kruz matte UI).
 */
@Composable
fun KruzInlinePostTombstone(
    reason: PostTombstoneReason,
    modifier: Modifier = Modifier,
    onLearnMore: (() -> Unit)? = null,
) {
    val p = LocalKruzPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(p.bgSubtle)
            .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = reason.message,
            color = p.inkMuted,
            fontSize = 13.5.sp,
            lineHeight = 18.sp,
            modifier = Modifier.weight(1f),
        )
        if (onLearnMore != null && reason == PostTombstoneReason.DELETED_MODERATOR) {
            Spacer(Modifier.width(10.dp))
            Text(
                text = "Learn more",
                color = p.brand,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable(onClick = onLearnMore),
            )
        }
    }
}

/**
 * Full-page X-style deleted/not-found post screen in Kruz matte style.
 */
@Composable
fun KruzDeletedPostScreen(
    reason: PostTombstoneReason,
    onBack: () -> Unit,
    onGoHome: (() -> Unit)? = null,
    onSearch: (() -> Unit)? = null,
    onLearnMore: (() -> Unit)? = null,
) {
    val p = LocalKruzPalette.current
    val isMissing = reason == PostTombstoneReason.NOT_FOUND
    val headline = if (isMissing) "Hmm... this post doesn't exist." else reason.message
    val subtitle = when (reason) {
        PostTombstoneReason.NOT_FOUND -> "It may have been deleted, or the link is no longer valid."
        PostTombstoneReason.DELETED_MODERATOR -> "Kruz removes posts that violate the Kruz Rules to keep campuses safe."
        PostTombstoneReason.AUTHOR_SUSPENDED -> "Kruz suspends accounts that violate the Kruz Rules."
        else -> "The author removed this post, so its content is no longer available."
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bgCanvas)
            .navigationBarsPadding(),
    ) {
        Column(modifier = Modifier.fillMaxWidth().background(p.bgCanvas).statusBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(p.bgCard)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(18.dp))
                }
                Text(
                    text = "Post",
                    color = p.inkPrimary,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 17.sp,
                    letterSpacing = (-0.3).sp,
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = p.borderHairline)
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(p.bgSubtle)
                    .border(1.dp, p.borderHairline, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (reason == PostTombstoneReason.DELETED_MODERATOR) KruzIcons.FlagFill else KruzIcons.EyeSlash,
                    contentDescription = null,
                    tint = p.inkMuted,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = headline,
                color = p.inkPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.4).sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = subtitle,
                color = p.inkMuted,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(22.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onGoHome != null) {
                    Text(
                        text = "Go home",
                        color = p.btnSolidInk,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(p.btnSolidBg)
                            .clickable(onClick = onGoHome)
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                    )
                }
                if (onSearch != null) {
                    Text(
                        text = "Search posts",
                        color = p.inkPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(p.bgSubtle)
                            .border(1.dp, p.borderStrong, CircleShape)
                            .clickable(onClick = onSearch)
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                    )
                }
            }
            if (onLearnMore != null && (reason == PostTombstoneReason.DELETED_MODERATOR || reason == PostTombstoneReason.AUTHOR_SUSPENDED)) {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Learn more",
                    color = p.brand,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable(onClick = onLearnMore),
                )
            }
        }
    }
}
