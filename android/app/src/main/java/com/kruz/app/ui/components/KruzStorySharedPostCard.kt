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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.model.StorySharedPostData

/**
 * TikTok-style interactive shared post card rendered inside Kruz Stories.
 * Preserves the original post/reel aspect ratio without cropping and keeps org square frames
 * and affiliate badges accurate.
 */
@Composable
fun KruzStorySharedPostCard(
    post: StorySharedPostData,
    showTapPrompt: Boolean = false,
    onCardClick: () -> Unit = {},
    onOpenClick: () -> Unit = onCardClick,
    modifier: Modifier = Modifier,
) {
    val kindLabel = when (post.postKind.lowercase()) {
        "reel" -> "Watch reel"
        "squad" -> "View thread"
        else -> "View post"
    }
    val hasMedia = !post.mediaUrl.isNullOrBlank() || !post.thumbnailUrl.isNullOrBlank()
    val previewUrl = post.thumbnailUrl?.takeIf { it.isNotBlank() } ?: post.mediaUrl

    Column(
        modifier = modifier
            .widthIn(max = 304.dp)
            .fillMaxWidth(0.82f)
            .shadow(16.dp, RoundedCornerShape(22.dp))
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xF215171F))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
            .clickable(onClick = onCardClick),
    ) {
        // Optional lossless media preview with dark ambient backing
        if (hasMedia && previewUrl != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 140.dp, max = 260.dp)
                    .background(Color(0xFF0A0B0E)),
                contentAlignment = Alignment.Center,
            ) {
                KruzMediaImage(
                    resId = null,
                    url = previewUrl,
                    contentDescription = post.title.ifBlank { post.body },
                    contentScale = ContentScale.Fit,
                    maxDecodeDim = 1080,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp, max = 260.dp),
                )
                if (post.isVideo || post.postKind.equals("reel", ignoreCase = true)) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color(0xA6000000))
                            .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.PlayFill, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }
                if (!post.community.isNullOrBlank()) {
                    Text(
                        post.community,
                        color = Color.White,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                            .clip(CircleShape)
                            .background(Color(0xB8000000))
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                    )
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Author row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                KruzAvatar(
                    initials = post.authorName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "K" },
                    colorHex = 0xFF2E323B,
                    avatarUrl = post.authorAvatarUrl,
                    isSquare = post.authorIsSquare,
                    size = 28.dp,
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            post.authorName.ifBlank { "@${post.authorHandle}" },
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (post.authorVerified) {
                            VerifiedBadge(size = 11.5.dp, isOrg = post.authorIsSquare, isGov = post.authorIsGov)
                        }
                        if (!post.authorAffiliatedOrg.isNullOrBlank()) {
                            KruzAffiliateBadge(orgName = post.authorAffiliatedOrg, avatarUrl = post.authorAffiliatedOrgAvatarUrl, size = 12.dp)
                        }
                    }
                    Text(
                        buildString {
                            if (post.authorHandle.isNotBlank()) append("@${post.authorHandle}")
                            if (!hasMedia && !post.community.isNullOrBlank()) {
                                if (isNotEmpty()) append(" · ")
                                append(post.community)
                            }
                        },
                        color = Color.White.copy(alpha = 0.62f),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (post.title.isNotBlank()) {
                Text(
                    post.title,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (post.body.isNotBlank()) {
                Text(
                    post.body,
                    color = Color.White.copy(alpha = 0.88f),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    maxLines = if (hasMedia) 3 else 6,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Footer CTA
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    KruzLogoMark(size = 14.dp)
                    Text(
                        post.postKind.replaceFirstChar { it.uppercase() },
                        color = Color.White.copy(alpha = 0.56f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (showTapPrompt) Color(0xFFFF5A36) else Color.White.copy(alpha = 0.14f))
                        .clickable(onClick = onOpenClick)
                        .padding(horizontal = 11.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        kindLabel,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Icon(KruzIcons.ArrowRightBold, contentDescription = null, tint = Color.White, modifier = Modifier.size(10.dp))
                }
            }
        }
    }
}
