package com.kruz.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.model.BookmarkedCommentItem
import com.kruz.app.model.PulsePostItem
import com.kruz.app.model.ReelCardItem
import com.kruz.app.model.SquadThreadItem
import com.kruz.app.ui.components.KruzAffiliateBadge
import com.kruz.app.ui.components.KruzAvatar
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.KruzMenuAction
import com.kruz.app.ui.components.KruzMoreMenu
import com.kruz.app.ui.components.VerifiedBadge
import com.kruz.app.ui.theme.LocalKruzPalette

/** Full-screen Bookmarks hub across saved Pulse posts, Squad threads, Reels & comments. */
@Composable
fun BookmarksScreen(
    posts: List<PulsePostItem>,
    squads: List<SquadThreadItem>,
    reels: List<ReelCardItem>,
    savedComments: List<BookmarkedCommentItem> = emptyList(),
    userHandle: String = "",
    onOpenPulsePost: (String) -> Unit,
    onOpenSquadPost: (String) -> Unit,
    onOpenReels: () -> Unit,
    onOpenCommentPost: (String, String) -> Unit = { _, _ -> },
    onToggleBookmarkPulse: (String) -> Unit,
    onToggleBookmarkSquad: (String) -> Unit,
    onToggleBookmarkReel: (String) -> Unit,
    onToggleBookmarkComment: (String) -> Unit = {},
    onClearAll: () -> Unit,
    onBack: () -> Unit,
) {
    val p = LocalKruzPalette.current
    var tab by remember { mutableStateOf("all") }
    var query by remember { mutableStateOf("") }

    val q = query.trim()
    val savedPosts = posts.filter { it.bookmarked && (q.isEmpty() || it.body.contains(q, ignoreCase = true) || it.authorName.contains(q, ignoreCase = true)) }
    val savedSquads = squads.filter { it.bookmarked && (q.isEmpty() || it.title.contains(q, ignoreCase = true) || it.community.contains(q, ignoreCase = true)) }
    val savedReels = reels.filter { it.bookmarked && (q.isEmpty() || it.caption.contains(q, ignoreCase = true) || it.creatorHandle.contains(q, ignoreCase = true)) }
    val filteredComments = savedComments.filter { q.isEmpty() || it.body.contains(q, ignoreCase = true) || it.handle.contains(q, ignoreCase = true) || it.authorName.contains(q, ignoreCase = true) }
    val totalCount = savedPosts.size + savedSquads.size + savedReels.size + filteredComments.size

    val visibleEmpty = when (tab) {
        "posts" -> savedPosts.isEmpty()
        "squads" -> savedSquads.isEmpty()
        "reels" -> savedReels.isEmpty()
        "comments" -> filteredComments.isEmpty()
        else -> totalCount == 0
    }

    Column(modifier = Modifier.fillMaxSize().background(p.bgCanvas).navigationBarsPadding()) {
        Column(modifier = Modifier.fillMaxWidth().background(p.bgCanvas).statusBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(modifier = Modifier.size(34.dp).clip(CircleShape).background(p.bgCard).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
                        Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(18.dp))
                    }
                    Column {
                        Text("Bookmarks", color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                        Text(
                            if (userHandle.isNotBlank()) "@$userHandle · $totalCount saved" else "$totalCount saved",
                            color = p.inkMuted,
                            fontSize = 12.sp,
                        )
                    }
                }
                KruzMoreMenu(
                    iconSize = 20.dp,
                    tint = p.inkSecondary,
                    items = listOf(
                        KruzMenuAction("Clear all bookmarks", KruzIcons.XBold, destructive = true) { onClearAll() },
                    ),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .height(38.dp)
                    .clip(CircleShape)
                    .background(p.bgSubtle)
                    .border(1.dp, p.borderHairline, CircleShape)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(KruzIcons.MagnifyingGlassBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(15.dp))
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    textStyle = TextStyle(color = p.inkPrimary, fontSize = 13.5.sp),
                    cursorBrush = SolidColor(p.brand),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner -> if (query.isEmpty()) Text("Search Bookmarks", color = p.inkMuted, fontSize = 13.5.sp); inner() },
                )
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                listOf(
                    "all" to "All ($totalCount)",
                    "posts" to "Posts (${savedPosts.size})",
                    "squads" to "Squads (${savedSquads.size})",
                    "reels" to "Reels (${savedReels.size})",
                    "comments" to "Replies (${filteredComments.size})",
                ).forEach { (id, label) ->
                    val active = tab == id
                    Box(modifier = Modifier.weight(1f).height(42.dp).clickable { tab = id }, contentAlignment = Alignment.Center) {
                        Text(label, color = if (active) p.inkPrimary else p.inkMuted, fontSize = 11.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (active) {
                            Box(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(0.64f).height(2.dp).clip(CircleShape).background(p.inkPrimary))
                        }
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
        }

        if (visibleEmpty) {
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 28.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(KruzIcons.BookmarkSimple, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(34.dp))
                Spacer(Modifier.height(10.dp))
                Text("Save posts, Squads, Reels & comments for later", color = p.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(6.dp))
                Text("Bookmark anything you want to revisit. Only you can see what you save.", color = p.inkMuted, fontSize = 13.5.sp, textAlign = TextAlign.Center, lineHeight = 19.sp)
            }
        } else {
            LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
                if (tab == "all" || tab == "posts") {
                    items(savedPosts, key = { "bp-${it.id}" }) { post ->
                        Column(modifier = Modifier.fillMaxWidth().clickable { onOpenPulsePost(post.id) }) {
                            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        KruzAvatar(post.initials, post.accentHex, post.avatarRes, avatarUrl = post.avatarUrl, size = 34.dp, isSquare = post.isSquareAvatar)
                                        Column {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text(post.authorName, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                                if (post.verified) VerifiedBadge(size = 12.5.dp, isOrg = post.isSquareAvatar, isGov = post.isGov)
                                            }
                                            Text("@${post.handle} · ${post.timeAgo}", color = p.inkMuted, fontSize = 12.sp)
                                        }
                                    }
                                    Icon(
                                        KruzIcons.BookmarkSimpleFill,
                                        contentDescription = "Remove bookmark",
                                        tint = p.brand,
                                        modifier = Modifier.size(18.dp).clickable { onToggleBookmarkPulse(post.id) },
                                    )
                                }
                                Text(post.body, color = p.inkPrimary, fontSize = 14.5.sp, lineHeight = 20.5.sp)
                                if (post.imageRes != null) {
                                    Image(
                                        painter = painterResource(post.imageRes),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(12.dp)),
                                    )
                                }
                            }
                            HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                        }
                    }
                }

                if (tab == "all" || tab == "squads") {
                    items(savedSquads, key = { "bs-${it.id}" }) { sq ->
                        Column(modifier = Modifier.fillMaxWidth().clickable { onOpenSquadPost(sq.id) }) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top,
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("${sq.community} · ${sq.flair} · ${sq.timeAgo}", color = p.inkMuted, fontSize = 12.sp)
                                    Text(sq.title, color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, lineHeight = 20.sp)
                                    Text("${sq.score} upvotes · ${sq.campus}", color = p.inkSecondary, fontSize = 12.5.sp)
                                }
                                Icon(
                                    KruzIcons.BookmarkSimpleFill,
                                    contentDescription = "Remove saved thread",
                                    tint = p.brand,
                                    modifier = Modifier.size(18.dp).clickable { onToggleBookmarkSquad(sq.id) },
                                )
                            }
                            HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                        }
                    }
                }

                if (tab == "all" || tab == "reels") {
                    items(savedReels, key = { "br-${it.id}" }) { r ->
                        Column(modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenReels)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                com.kruz.app.ui.components.KruzMediaImage(
                                    resId = r.posterRes,
                                    url = r.posterUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.width(56.dp).height(74.dp).clip(RoundedCornerShape(10.dp)),
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text("@${r.creatorHandle}", color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                    Text(r.caption, color = p.inkSecondary, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Icon(KruzIcons.MusicNotesFill, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(12.dp))
                                        Text(r.soundTitle, color = p.inkMuted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                Icon(
                                    KruzIcons.BookmarkSimpleFill,
                                    contentDescription = "Remove saved reel",
                                    tint = p.brand,
                                    modifier = Modifier.size(18.dp).clickable { onToggleBookmarkReel(r.id) },
                                )
                            }
                            HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                        }
                    }
                }

                if (tab == "all" || tab == "comments") {
                    items(filteredComments, key = { "bc-${it.id}" }) { c ->
                        Column(modifier = Modifier.fillMaxWidth().clickable { onOpenCommentPost(c.postKind, c.postId) }) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        KruzAvatar(
                                            initials = c.authorName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).ifBlank { c.handle.take(2) },
                                            colorHex = 0xFF2E323B,
                                            avatarUrl = c.avatarUrl,
                                            isSquare = c.isSquareAvatar,
                                            size = 32.dp,
                                        )
                                        Column {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text(c.authorName.ifBlank { "@${c.handle}" }, color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                if (c.verified) VerifiedBadge(size = 12.dp, isOrg = c.isOrg, isGov = c.isGov)
                                                if (!c.affiliatedOrg.isNullOrBlank()) {
                                                    KruzAffiliateBadge(orgName = c.affiliatedOrg, avatarUrl = c.affiliatedOrgAvatarUrl, size = 12.dp)
                                                }
                                            }
                                            Text(
                                                "@${c.handle}${if (c.timeAgo.isNotBlank()) " · ${c.timeAgo}" else ""} · Reply",
                                                color = p.inkMuted,
                                                fontSize = 11.5.sp,
                                            )
                                        }
                                    }
                                    Icon(
                                        KruzIcons.BookmarkSimpleFill,
                                        contentDescription = "Remove saved comment",
                                        tint = p.brand,
                                        modifier = Modifier.size(18.dp).clickable { onToggleBookmarkComment(c.id) },
                                    )
                                }
                                Text(c.body, color = p.inkPrimary, fontSize = 14.sp, lineHeight = 20.sp)
                                if (c.postBody.isNotBlank() || c.postAuthorHandle.isNotBlank()) {
                                    Text(
                                        "On @${c.postAuthorHandle}: ${c.postBody}",
                                        color = p.inkMuted,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(p.bgSubtle)
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                            }
                            HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                        }
                    }
                }
            }
        }
    }
}
