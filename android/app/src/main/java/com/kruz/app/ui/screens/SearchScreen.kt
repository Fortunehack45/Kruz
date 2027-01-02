package com.kruz.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import android.content.Context
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.R
import com.kruz.app.data.KruzFastCache
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.model.CommunityItem
import com.kruz.app.model.PulsePostItem
import com.kruz.app.model.ReelCardItem
import com.kruz.app.model.SquadThreadItem
import com.kruz.app.model.UserSearchHistoryItem
import com.kruz.app.ui.components.KruzAffiliateBadge
import com.kruz.app.ui.components.KruzCenteredFeedContainer
import com.kruz.app.ui.components.KruzDraggableSheet
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.KruzMediaGrid
import com.kruz.app.ui.components.KruzMentionUser
import com.kruz.app.ui.components.KRUZ_MENTION_USERS
import com.kruz.app.ui.components.KruzPulsePostCard
import com.kruz.app.ui.components.KruzPosture
import com.kruz.app.ui.components.KruzRichText
import com.kruz.app.ui.components.KruzAvatar
import com.kruz.app.ui.components.KruzSquadPostCard
import com.kruz.app.ui.components.KruzTwoPaneLayout
import com.kruz.app.ui.components.LocalKruzLayoutInfo
import com.kruz.app.ui.components.VerifiedBadge
import com.kruz.app.ui.components.kruzImeNavPadding
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

private data class SearchTrend(val topic: String, val subtitle: String, val count: String)
private data class SearchCommunity(
    val id: String,
    val name: String,
    val title: String,
    val mono: String,
    val bgHex: Long,
    val avatarRes: Int?,
    val avatarUrl: String?,
    val campus: String,
    val membersCount: Int,
    val members: String,
    val joined: Boolean,
    val desc: String,
)
private data class SearchPublicGroup(
    val id: String,
    val title: String,
    val mono: String,
    val bgHex: Long,
    val avatarUrl: String?,
    val members: String,
    val desc: String,
    val inviteCode: String,
)
/** Account ID registered with fortunedomination@gmail.com — always pinned #1 in Who to Follow. */
const val PINNED_WHO_TO_FOLLOW_ID = "b388ea86-562a-4059-93e1-a396942860a1"
const val MAX_WHO_TO_FOLLOW = 10

/**
 * Orders Who to Follow candidates:
 *  - Deduplicates by lowercase handle.
 *  - Pins `fortunedomination@gmail.com` (`PINNED_WHO_TO_FOLLOW_ID` / `isFeatured` / `@fortune`) at index 0.
 *  - Returns all candidates when total <= `maxCount` (10).
 *  - Shuffles the non-pinned pool when total > `maxCount` and caps at `maxCount`.
 */
fun <T> orderWhoToFollow(
    items: List<T>,
    maxCount: Int = MAX_WHO_TO_FOLLOW,
    idOf: (T) -> String? = { null },
    handleOf: (T) -> String,
    isFeatured: (T) -> Boolean = { false },
    rng: kotlin.random.Random = kotlin.random.Random,
): List<T> {
    val seen = mutableSetOf<String>()
    val unique = mutableListOf<T>()
    for (item in items) {
        val h = handleOf(item).trim().removePrefix("@").lowercase()
        if (h.isBlank() || !seen.add(h)) continue
        unique.add(item)
    }
    val pinned = unique.firstOrNull { item ->
        idOf(item) == PINNED_WHO_TO_FOLLOW_ID ||
            isFeatured(item) ||
            handleOf(item).trim().removePrefix("@").equals("fortune", ignoreCase = true)
    }
    val others = if (pinned != null) unique.filter { it !== pinned }.toMutableList() else unique.toMutableList()
    if (unique.size > maxCount) {
        others.shuffle(rng)
    }
    val restLimit = (maxCount - if (pinned != null) 1 else 0).coerceAtLeast(0)
    return if (pinned != null) listOf(pinned) + others.take(restLimit) else others.take(maxCount)
}

private data class SearchPersonItem(
    val id: String? = null,
    val isFeatured: Boolean = false,
    val handle: String,
    val name: String,
    val avatarUrl: String?,
    val verified: Boolean,
    val isOrg: Boolean,
    val isGov: Boolean,
    val affiliatedOrg: String?,
    val affiliatedOrgAvatarUrl: String?,
)

private val SEARCH_TRENDS: List<SearchTrend> = emptyList()
private val SEARCH_COMMUNITIES: List<SearchCommunity> = emptyList()

private val SEARCH_PEOPLE_AFFILIATIONS = emptyMap<String, String>()

private fun fmtCompact(n: Int): String = if (n >= 1000) {
    val v = n / 1000.0
    val s = String.format(Locale.US, "%.1f", v)
    if (s.endsWith(".0")) "${v.toInt()}K" else "${s}K"
} else "$n"

/** Full-screen Unified Multi-Vertical Search: Top · Posts · Reels · Squads · People. */
@Composable
fun SearchScreen(
    posts: List<PulsePostItem>,
    reels: List<ReelCardItem>,
    threads: List<SquadThreadItem>,
    communities: List<CommunityItem> = emptyList(),
    isLoading: Boolean = false,
    currentUserHandle: String = "",
    initialQuery: String = "",
    initialTab: Int = 0, // 0=Top, 1=Posts, 2=Reels, 3=Squads, 4=People
    onOpenPost: (String) -> Unit,
    onOpenQuotedPost: (com.kruz.app.model.QuotedPostSnapshot) -> Unit = { q -> onOpenPost(q.parentPostId?.takeIf { it.isNotBlank() } ?: q.id) },
    onOpenReel: (String) -> Unit,
    onOpenSquad: (String) -> Unit,
    onOpenCommunity: (String) -> Unit = {},
    onToggleJoinCommunity: (String) -> Unit = {},
    onJoinPublicGroup: (String, String) -> Unit = { _, _ -> },
    onToggleLikePulse: (String) -> Unit = {},
    onToggleBookmarkPulse: (String) -> Unit = {},
    onOpenRepostMenuPulse: (PulsePostItem) -> Unit = {},
    onOpenShareSheetPulse: (PulsePostItem) -> Unit = {},
    onOpenPostMarketPulse: (PulsePostItem) -> Unit = {},
    onVotePollPulse: (String, String) -> Unit = { _, _ -> },
    onVoteSquad: (String, Int) -> Unit = { _, _ -> },
    onToggleJoinSquad: (String) -> Unit = {},
    onOpenRepostMenuSquad: (SquadThreadItem) -> Unit = {},
    onOpenShareSheetSquad: (SquadThreadItem) -> Unit = {},
    onOpenPostMarketSquad: (SquadThreadItem) -> Unit = {},
    onOpenProfile: (String) -> Unit,
    onClose: () -> Unit,
    onToast: (String) -> Unit = {},
) {
    val ctx = LocalContext.current
    val p = LocalKruzPalette.current
    val scope = rememberCoroutineScope()
    val tabs = listOf("Top", "Posts", "Reels", "Squads", "People")
    var query by remember { mutableStateOf(initialQuery) }
    var activeTab by remember { mutableIntStateOf(initialTab.coerceIn(0, tabs.lastIndex)) }
    val histKey = remember(KruzSupabaseClient.currentUserId) {
        "kruz_search_hist_${KruzSupabaseClient.currentUserId ?: "guest"}_global"
    }
    fun loadLocalHist(): List<UserSearchHistoryItem> {
        val raw = ctx.getSharedPreferences("kruz_search_history", Context.MODE_PRIVATE).getString(histKey, null)
            ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val qStr = o.optString("query")
                    if (qStr.isNotBlank()) {
                        add(
                            UserSearchHistoryItem(
                                id = o.optString("id").ifBlank { qStr },
                                scope = "global",
                                query = qStr,
                                resultType = o.optString("result_type").ifBlank { "query" },
                                targetHandle = o.optString("target_handle").takeIf { it.isNotBlank() },
                                targetLabel = o.optString("target_label").takeIf { it.isNotBlank() },
                                targetAvatarUrl = o.optString("target_avatar_url").takeIf { it.isNotBlank() },
                            ),
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }
    fun saveLocalHist(list: List<UserSearchHistoryItem>) {
        val arr = JSONArray()
        list.take(25).forEach { it ->
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("query", it.query)
                    .put("result_type", it.resultType)
                    .put("target_handle", it.targetHandle ?: JSONObject.NULL)
                    .put("target_label", it.targetLabel ?: JSONObject.NULL)
                    .put("target_avatar_url", it.targetAvatarUrl ?: JSONObject.NULL),
            )
        }
        ctx.getSharedPreferences("kruz_search_history", Context.MODE_PRIVATE).edit().putString(histKey, arr.toString()).apply()
    }
    var recents by remember(histKey) { mutableStateOf(loadLocalHist()) }
    LaunchedEffect(histKey, currentUserHandle) {
        if (KruzSupabaseClient.isSignedIn) {
            val remote = KruzSupabaseClient.fetchSearchHistory(scope = "global", limit = 20)
            if (remote.isNotEmpty()) {
                recents = remote
                saveLocalHist(remote)
            }
        }
    }
    val globalFollowed by KruzFastCache.followingHandlesFlow.collectAsState()
    var followedHandles by remember { mutableStateOf(globalFollowed) }
    LaunchedEffect(globalFollowed) { followedHandles = globalFollowed }
    var livePeople by remember { mutableStateOf<List<SearchPersonItem>>(emptyList()) }
    var suggestedPeople by remember { mutableStateOf<List<SearchPersonItem>>(emptyList()) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var filterCampus by remember { mutableStateOf("All") }
    var sortBy by remember { mutableStateOf("Relevant") }
    var fetchedCommunities by remember { mutableStateOf<List<CommunityItem>>(emptyList()) }
    var publicGroups by remember { mutableStateOf<List<SearchPublicGroup>>(emptyList()) }
    var joinedGroups by remember { mutableStateOf(emptySet<String>()) }
    var isLoadingDiscovery by remember { mutableStateOf(true) }
    var isSearchingPeople by remember { mutableStateOf(false) }

    // Hydrate real followed handles whenever currentUserHandle settles or account switches
    LaunchedEffect(currentUserHandle) {
        if (KruzSupabaseClient.isSignedIn) {
            runCatching {
                val mine = KruzSupabaseClient.fetchMyFollowingHandles()
                if (mine.isNotEmpty()) followedHandles = mine
            }
        }
    }

    // Live-fetch public communities (even with 0 posts) & public group chats from Supabase
    LaunchedEffect(Unit) {
        isLoadingDiscovery = true
        runCatching {
            val sugArr = KruzSupabaseClient.fetchSuggestedCreators(MAX_WHO_TO_FOLLOW).getOrNull()
            if (sugArr != null && sugArr.length() > 0) {
                val preFollowed = mutableSetOf<String>()
                val rawList = buildList {
                    for (i in 0 until sugArr.length()) {
                        val u = sugArr.optJSONObject(i) ?: continue
                        val h = KruzSupabaseClient.optClean(u, "handle") ?: continue
                        val name = KruzSupabaseClient.optClean(u, "display_name") ?: h
                        val tier = KruzSupabaseClient.optClean(u, "account_tier") ?: "free"
                        val isOrg = tier.startsWith("org_")
                        val isGov = tier == "gov_school"
                        if (u.optBoolean("is_following", false)) {
                            preFollowed.add(h.lowercase())
                            KruzFastCache.setFollowState(h, true)
                        }
                        add(
                            SearchPersonItem(
                                id = KruzSupabaseClient.optClean(u, "id"),
                                isFeatured = u.optBoolean("is_featured", false),
                                handle = h,
                                name = name,
                                avatarUrl = KruzSupabaseClient.optClean(u, "avatar_url"),
                                verified = u.optBoolean("verified", tier != "free"),
                                isOrg = isOrg,
                                isGov = isGov,
                                affiliatedOrg = KruzSupabaseClient.optClean(u, "affiliated_org"),
                                affiliatedOrgAvatarUrl = KruzSupabaseClient.optClean(u, "affiliated_org_avatar_url"),
                            ),
                        )
                    }
                }
                suggestedPeople = orderWhoToFollow(
                    items = rawList,
                    maxCount = MAX_WHO_TO_FOLLOW,
                    idOf = { it.id },
                    handleOf = { it.handle },
                    isFeatured = { it.isFeatured },
                )
                if (preFollowed.isNotEmpty()) followedHandles = followedHandles + preFollowed
            }
        }
        runCatching {
            val commArr = KruzSupabaseClient.fetchCommunities(60)
            val list = buildList {
                for (i in 0 until commArr.length()) {
                    val c = commArr.optJSONObject(i) ?: continue
                    val slug = c.optString("slug")
                    if (slug.isBlank() || c.optBoolean("is_private", false)) continue
                    val hexStr = (KruzSupabaseClient.optClean(c, "accent_color") ?: "#FF4F04").removePrefix("#")
                    val hexVal = ("FF$hexStr").toLongOrNull(16) ?: 0xFFFF4F04L
                    add(
                        CommunityItem(
                            slug = slug,
                            name = KruzSupabaseClient.optClean(c, "name") ?: slug.removePrefix("k/"),
                            description = KruzSupabaseClient.optClean(c, "description") ?: "",
                            campus = KruzSupabaseClient.optClean(c, "campus") ?: "ALL",
                            accentHex = hexVal,
                            avatarUrl = KruzSupabaseClient.optClean(c, "icon_url"),
                            bannerUrl = KruzSupabaseClient.optClean(c, "banner_url"),
                            membersCount = c.optInt("members_count", 0),
                            isPrivate = false,
                        ),
                    )
                }
            }
            if (list.isNotEmpty()) fetchedCommunities = list
        }
        runCatching {
            val grpArr = KruzSupabaseClient.fetchPublicGroups(40)
            val gList = buildList {
                for (i in 0 until grpArr.length()) {
                    val g = grpArr.optJSONObject(i) ?: continue
                    val id = KruzSupabaseClient.optClean(g, "id") ?: continue
                    val title = KruzSupabaseClient.optClean(g, "title") ?: continue
                    val hexStr = (KruzSupabaseClient.optClean(g, "accent_color") ?: "#FF4F04").removePrefix("#")
                    val hexVal = ("FF$hexStr").toLongOrNull(16) ?: 0xFFFF4F04L
                    val mono = title.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "GR" }
                    add(
                        SearchPublicGroup(
                            id = id,
                            title = title,
                            mono = mono,
                            bgHex = hexVal,
                            avatarUrl = KruzSupabaseClient.optClean(g, "avatar_url"),
                            members = fmtCompact(g.optInt("members_count", 1)),
                            desc = KruzSupabaseClient.optClean(g, "description") ?: "Public group chat",
                            inviteCode = KruzSupabaseClient.optClean(g, "invite_code") ?: "",
                        ),
                    )
                }
            }
            publicGroups = gList
        }
        isLoadingDiscovery = false
    }

    val q = query.trim().lowercase()
    val liveTrends = remember(posts, threads) {
        val tags = posts.flatMap { Regex("#([A-Za-z0-9_]{2,24})").findAll(it.body).map { m -> "#${m.groupValues[1]}" }.toList() }
            .groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }.take(5)
            .map { (tag, cnt) -> SearchTrend(tag, "Trending · Posts", "$cnt post${if (cnt == 1) "" else "s"}") }
        if (tags.isNotEmpty()) tags else threads.take(5).map { SearchTrend(it.community, "Active Squad", "${it.commentCount} replies") }
    }

    val matchedPosts = remember(q, posts, filterCampus, sortBy) {
        if (q.isEmpty()) emptyList() else posts.filter {
            val campusOk = filterCampus == "All" || it.campus.equals(filterCampus, ignoreCase = true)
            campusOk && (
                it.body.lowercase().contains(q) ||
                    it.authorName.lowercase().contains(q) ||
                    it.handle.lowercase().contains(q) ||
                    it.campus.lowercase().contains(q)
                )
        }.let { if (sortBy == "Latest") it else it.sortedByDescending { post -> post.likes + post.reposts * 2 } }
    }

    val matchedReels = remember(q, reels, filterCampus) {
        if (q.isEmpty()) emptyList() else reels.filter {
            val campusOk = filterCampus == "All" || it.campus.equals(filterCampus, ignoreCase = true)
            campusOk && (
                it.caption.lowercase().contains(q) ||
                    it.creatorHandle.lowercase().contains(q) ||
                    it.soundTitle.lowercase().contains(q) ||
                    it.campus.lowercase().contains(q) ||
                    it.badge.lowercase().contains(q)
                )
        }
    }

    val liveCommunities = remember(communities, fetchedCommunities) {
        val merged = LinkedHashMap<String, CommunityItem>()
        communities.filter { !it.isPrivate }.forEach { merged[it.slug.lowercase()] = it }
        fetchedCommunities.filter { !it.isPrivate }.forEach { merged.putIfAbsent(it.slug.lowercase(), it) }
        merged.values.map { c ->
            val mono = c.name.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { c.slug.removePrefix("k/").take(2).uppercase() }
            SearchCommunity(
                id = c.slug,
                name = c.slug,
                title = c.name,
                mono = mono,
                bgHex = c.accentHex,
                avatarRes = null,
                avatarUrl = c.avatarUrl,
                campus = c.campus,
                membersCount = c.membersCount,
                members = fmtCompact(c.membersCount),
                joined = c.joined,
                desc = c.description.ifBlank { c.name },
            )
        }
    }

    LaunchedEffect(q) {
        if (q.isEmpty() || !KruzSupabaseClient.isSignedIn) {
            livePeople = emptyList()
            isSearchingPeople = false
            return@LaunchedEffect
        }
        isSearchingPeople = true
        runCatching {
            val arr = KruzSupabaseClient.searchProfiles(q.removePrefix("@"), limit = 20)
            val parsed = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val h = KruzSupabaseClient.optClean(o, "handle") ?: continue
                    val tier = o.optString("account_tier", "free")
                    val shape = o.optString("badge_shape", "circle")
                    if (o.has("is_following")) {
                        KruzFastCache.setFollowState(h, o.optBoolean("is_following", false))
                    }
                    add(
                        SearchPersonItem(
                            handle = h,
                            name = KruzSupabaseClient.optClean(o, "display_name") ?: h,
                            avatarUrl = KruzSupabaseClient.optClean(o, "avatar_url"),
                            verified = tier != "free" && tier.isNotBlank(),
                            isOrg = shape == "square" || tier.startsWith("org_"),
                            isGov = tier == "gov",
                            affiliatedOrg = KruzSupabaseClient.optClean(o, "affiliated_org"),
                            affiliatedOrgAvatarUrl = KruzSupabaseClient.optClean(o, "affiliated_org_avatar_url"),
                        ),
                    )
                }
            }
            livePeople = parsed
        }
        isSearchingPeople = false
    }

    val matchedCommunities = remember(q, liveCommunities, filterCampus) {
        if (q.isEmpty()) emptyList() else liveCommunities.filter {
            val campusOk = filterCampus == "All" || it.campus.equals("ALL", ignoreCase = true) || it.campus.equals(filterCampus, ignoreCase = true)
            campusOk && (
                it.name.lowercase().contains(q) ||
                    it.title.lowercase().contains(q) ||
                    it.desc.lowercase().contains(q) ||
                    it.campus.lowercase().contains(q)
                )
        }
    }

    val matchedGroups = remember(q, publicGroups) {
        if (q.isEmpty()) emptyList() else publicGroups.filter {
            it.title.lowercase().contains(q) ||
                it.desc.lowercase().contains(q) ||
                it.inviteCode.lowercase().contains(q)
        }
    }

    val matchedThreads = remember(q, threads, filterCampus) {
        if (q.isEmpty()) emptyList() else threads.filter {
            val campusOk = filterCampus == "All" || it.campus.equals(filterCampus, ignoreCase = true)
            campusOk && (
                it.title.lowercase().contains(q) ||
                    it.body.lowercase().contains(q) ||
                    it.community.lowercase().contains(q) ||
                    it.author.lowercase().contains(q) ||
                    it.campus.lowercase().contains(q)
                )
        }
    }

    val matchedPeople = remember(q, livePeople) {
        if (q.isEmpty()) emptyList()
        else if (livePeople.isNotEmpty()) livePeople
        else KRUZ_MENTION_USERS.filter {
            it.name.lowercase().contains(q) || it.handle.lowercase().contains(q)
        }.map {
            SearchPersonItem(
                handle = it.handle,
                name = it.name,
                avatarUrl = null,
                verified = it.verified,
                isOrg = it.isOrg,
                isGov = false,
                affiliatedOrg = null,
                affiliatedOrgAvatarUrl = null,
            )
        }
    }

    fun recordHistoryEntry(
        rawQuery: String,
        resultType: String = "query",
        targetHandle: String? = null,
        targetLabel: String? = null,
        targetAvatarUrl: String? = null,
    ) {
        val clean = rawQuery.trim()
        if (clean.isEmpty()) return
        val localItem = UserSearchHistoryItem(
            id = "tmp-${resultType}-${clean.lowercase()}-${System.currentTimeMillis()}",
            scope = "global",
            query = clean,
            resultType = resultType,
            targetHandle = targetHandle,
            targetLabel = targetLabel,
            targetAvatarUrl = targetAvatarUrl,
        )
        val optimistic = (listOf(localItem) + recents.filterNot {
            (resultType == "profile" && !targetHandle.isNullOrBlank() && it.resultType == "profile" && it.targetHandle.equals(targetHandle, ignoreCase = true)) ||
                (resultType != "profile" && it.resultType == resultType && it.query.equals(clean, ignoreCase = true))
        }).take(20)
        recents = optimistic
        saveLocalHist(optimistic)
        if (KruzSupabaseClient.isSignedIn) {
            scope.launch {
                val savedItem = KruzSupabaseClient.recordSearchHistory(
                    query = clean,
                    scope = "global",
                    resultType = resultType,
                    targetHandle = targetHandle,
                    targetLabel = targetLabel,
                    targetAvatarUrl = targetAvatarUrl,
                )
                if (savedItem != null) {
                    val synced = (listOf(savedItem) + recents.filterNot {
                        it.id == localItem.id || it.id == savedItem.id ||
                            (savedItem.resultType == "profile" && !savedItem.targetHandle.isNullOrBlank() && it.targetHandle.equals(savedItem.targetHandle, ignoreCase = true)) ||
                            (savedItem.resultType != "profile" && it.query.equals(savedItem.query, ignoreCase = true))
                    }).take(20)
                    recents = synced
                    saveLocalHist(synced)
                }
            }
        }
    }

    fun selectQuery(term: String) {
        query = term
        recordHistoryEntry(term, resultType = "query")
    }

    // Record settled typed search queries (>= 2 chars) after 1.4s pause
    LaunchedEffect(query) {
        val clean = query.trim()
        if (clean.length < 2) return@LaunchedEffect
        delay(1400L)
        recordHistoryEntry(clean, resultType = "query")
    }

    val layout = LocalKruzLayoutInfo.current

    val searchHeader: @Composable (Boolean) -> Unit = { showTabsInHeader ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(p.bgCanvas)
                .statusBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(19.dp))
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(CircleShape)
                        .background(p.bgCard)
                        .border(1.dp, p.borderHairline, CircleShape)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(KruzIcons.MagnifyingGlassBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(16.dp))
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp),
                        cursorBrush = SolidColor(p.brand),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                if (query.trim().isNotEmpty()) recordHistoryEntry(query.trim(), resultType = "query")
                            },
                        ),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            if (query.isEmpty()) {
                                Text(
                                    "Search posts, reels, k/squads, people...",
                                    color = p.inkMuted,
                                    fontSize = 13.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            inner()
                        },
                    )
                    if (query.isNotEmpty()) {
                        Icon(
                            KruzIcons.XBold,
                            contentDescription = "Clear",
                            tint = p.inkMuted,
                            modifier = Modifier.size(15.dp).clickable { query = "" },
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(p.bgCard)
                        .clickable { showFilterSheet = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.SlidersHorizontal, contentDescription = "Filter", tint = p.inkPrimary, modifier = Modifier.size(17.dp))
                    if (filterCampus != "All" || sortBy != "Relevant") {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = (-6).dp, y = 6.dp)
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(p.brand),
                        )
                    }
                }
            }

            if (showTabsInHeader && q.isNotEmpty()) {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
                    tabs.forEachIndexed { idx, label ->
                        val active = activeTab == idx
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clickable { activeTab = idx },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                label,
                                color = if (active) p.inkPrimary else p.inkMuted,
                                fontSize = 13.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            )
                            if (active) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth(0.55f)
                                        .height(2.dp)
                                        .clip(CircleShape)
                                        .background(p.brand),
                                )
                            }
                        }
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
        }
    }

    val searchBody: @Composable (Modifier) -> Unit = { listModifier ->
            // Results / Explore Body
            LazyColumn(
                modifier = listModifier.kruzImeNavPadding(),
                contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (q.isEmpty()) {
                    // Zero-state: Persistent per-user Recent searches (Instagram/X style)
                    if (recents.isNotEmpty()) {
                        item(key = "recents") {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Recent", color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold)
                                    Text(
                                        "Clear all",
                                        color = p.brand,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.clickable {
                                            recents = emptyList()
                                            saveLocalHist(emptyList())
                                            if (KruzSupabaseClient.isSignedIn) {
                                                scope.launch { KruzSupabaseClient.clearSearchHistory("global") }
                                            }
                                        },
                                    )
                                }
                                recents.take(8).forEach { item ->
                                    val isProf = item.resultType == "profile" && !item.targetHandle.isNullOrBlank()
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                if (isProf) {
                                                    val h = item.targetHandle!!.removePrefix("@")
                                                    recordHistoryEntry(
                                                        rawQuery = item.targetLabel ?: h,
                                                        resultType = "profile",
                                                        targetHandle = h,
                                                        targetLabel = item.targetLabel,
                                                        targetAvatarUrl = item.targetAvatarUrl,
                                                    )
                                                    onOpenProfile(h)
                                                } else {
                                                    selectQuery(item.query)
                                                }
                                            }
                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        if (isProf) {
                                            KruzAvatar(
                                                initials = (item.targetLabel ?: item.targetHandle ?: "K").take(2).uppercase(),
                                                colorHex = 0xFF2E323B,
                                                avatarUrl = item.targetAvatarUrl,
                                                size = 38.dp,
                                            )
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .clip(CircleShape)
                                                    .background(p.bgCard)
                                                    .border(1.dp, p.borderHairline, CircleShape),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(KruzIcons.Clock, contentDescription = null, tint = p.inkSecondary, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                if (isProf) (item.targetLabel ?: "@${item.targetHandle}") else item.query,
                                                color = p.inkPrimary,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (isProf) {
                                                Text(
                                                    "@${item.targetHandle!!.removePrefix("@")}",
                                                    color = p.inkMuted,
                                                    fontSize = 12.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .clickable {
                                                    val next = recents.filterNot { it.id == item.id }
                                                    recents = next
                                                    saveLocalHist(next)
                                                    if (KruzSupabaseClient.isSignedIn && item.id.length == 36) {
                                                        scope.launch { KruzSupabaseClient.deleteSearchHistoryItem(item.id) }
                                                    }
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(KruzIcons.XBold, contentDescription = "Remove", tint = p.inkMuted, modifier = Modifier.size(13.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Trending
                    item(key = "trends-header") {
                        Text(
                            "Trending",
                            color = p.inkPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                    if (liveTrends.isEmpty()) {
                        item(key = "trends-empty") {
                            Text(
                                "Nothing trending yet.",
                                color = p.inkMuted,
                                fontSize = 13.5.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }
                    } else {
                        items(liveTrends, key = { it.topic }) { trend ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectQuery(trend.topic) }
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                                    Text(trend.subtitle, color = p.inkMuted, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                                    Text(trend.topic, color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                    Text(trend.count, color = p.inkSecondary, fontSize = 12.sp)
                                }
                                Icon(KruzIcons.ArrowUpRightBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    if (suggestedPeople.isNotEmpty()) {
                        item(key = "who-to-follow-hdr") {
                            SearchSectionTitle("Who to follow", null) {}
                        }
                        items(suggestedPeople.take(MAX_WHO_TO_FOLLOW), key = { "sug-${it.handle}" }) { user ->
                            val key = user.handle.lowercase()
                            val isFollowing = globalFollowed.contains(key) || followedHandles.contains(key)
                            SearchPersonRow(
                                user = user,
                                isFollowing = isFollowing,
                                onFollow = {
                                    val wasFollowing = isFollowing
                                    followedHandles = if (wasFollowing) followedHandles - key else followedHandles + key
                                    if (KruzSupabaseClient.isSignedIn) {
                                        scope.launch {
                                            val res = KruzSupabaseClient.toggleFollow(user.handle)
                                            val body = res.getOrNull()
                                            if (res.isFailure || body == null) {
                                                followedHandles = if (wasFollowing) followedHandles + key else followedHandles - key
                                                onToast("Could not update follow")
                                            } else {
                                                val nowFollowing = body.optBoolean("following", !wasFollowing)
                                                followedHandles = if (nowFollowing) followedHandles + key else followedHandles - key
                                            }
                                        }
                                    }
                                },
                                onClick = {
                                    recordHistoryEntry(
                                        rawQuery = user.name,
                                        resultType = "profile",
                                        targetHandle = user.handle,
                                        targetLabel = user.name,
                                        targetAvatarUrl = user.avatarUrl,
                                    )
                                    onOpenProfile(user.handle)
                                },
                            )
                        }
                    }

                    if (liveCommunities.isEmpty() && (isLoading || isLoadingDiscovery)) {
                        item(key = "explore-comms-skel") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
                                Text(
                                    "Explore Squads",
                                    color = p.inkPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    items(3) { com.kruz.app.ui.components.SearchCommunityCardSkeleton() }
                                }
                            }
                        }
                    } else if (liveCommunities.isNotEmpty()) {
                    // Explore Communities strip
                    item(key = "explore-comms") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
                            Text(
                                "Explore Squads",
                                color = p.inkPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(liveCommunities, key = { it.id }) { comm ->
                                    val isJoined = comm.joined
                                    Column(
                                        modifier = Modifier
                                            .width(172.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(p.bgSubtle)
                                            .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp))
                                            .clickable { onOpenCommunity(comm.id) }
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            KruzAvatar(comm.mono, comm.bgHex, comm.avatarRes, avatarUrl = comm.avatarUrl, size = 32.dp)
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(comm.name, color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                                Text("${comm.members} ${if (comm.membersCount == 1) "member" else "members"}", color = p.inkMuted, fontSize = 11.sp)
                                            }
                                        }
                                        Text(comm.desc, color = p.inkSecondary, fontSize = 12.sp, maxLines = 2, lineHeight = 16.sp)
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(30.dp)
                                                .clip(CircleShape)
                                                .background(if (isJoined) p.bgCard else p.btnSolidBg)
                                                .clickable { onToggleJoinCommunity(comm.id) },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                if (isJoined) "Joined" else "Join",
                                                color = if (isJoined) p.inkSecondary else p.btnSolidInk,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    }

                    // Trending Reels 2-column visual cards
                    item(key = "trending-reels") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
                            Text(
                                "Trending Reels",
                                color = p.inkPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                            if (reels.isEmpty() && isLoading) {
                                com.kruz.app.ui.components.SearchReelGridSkeleton()
                            } else {
                                ReelSearchGrid(reels = reels.take(2), onOpenReel = onOpenReel)
                            }
                        }
                    }
                } else {
                    // Active Search Results
                    val anyMatch = matchedPosts.isNotEmpty() || matchedReels.isNotEmpty() || matchedCommunities.isNotEmpty() || matchedGroups.isNotEmpty() || matchedThreads.isNotEmpty() || matchedPeople.isNotEmpty()

                    if ((isSearchingPeople || isLoading) && !anyMatch) {
                        item(key = "search-skel") {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                when (activeTab) {
                                    1 -> {
                                        com.kruz.app.ui.components.PulsePostSkeletonCard(withMedia = true)
                                        com.kruz.app.ui.components.PulsePostSkeletonCard(withMedia = false)
                                    }
                                    2 -> com.kruz.app.ui.components.SearchReelGridSkeleton()
                                    3 -> {
                                        com.kruz.app.ui.components.SquadThreadSkeletonCard(withMedia = false)
                                        com.kruz.app.ui.components.SquadThreadSkeletonCard(withMedia = true)
                                    }
                                    else -> {
                                        repeat(3) { com.kruz.app.ui.components.PersonRowSkeleton() }
                                        com.kruz.app.ui.components.PulsePostSkeletonCard(withMedia = false)
                                    }
                                }
                            }
                        }
                    } else if (!anyMatch) {
                        item(key = "empty") {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(36.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(KruzIcons.MagnifyingGlassBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(30.dp))
                                Text("No matches for \"$query\"", color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                Text("Try searching another keyword, handle, or #tag.", color = p.inkMuted, fontSize = 13.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("campus", "tech", "music").forEach { chip ->
                                        Text(
                                            chip,
                                            color = p.inkPrimary,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(p.bgCard)
                                                .clickable { selectQuery(chip) }
                                                .padding(horizontal = 13.dp, vertical = 7.dp),
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // PEOPLE section (Top or People tab)
                        if ((activeTab == 0 || activeTab == 4) && matchedPeople.isNotEmpty()) {
                            item(key = "people-hdr") {
                                SearchSectionTitle("People", if (activeTab == 0 && matchedPeople.size > 2) "See all" else null) { activeTab = 4 }
                            }
                            val peopleList = if (activeTab == 0) matchedPeople.take(2) else matchedPeople
                            items(peopleList, key = { "pe-${it.handle}" }) { user ->
                                val key = user.handle.lowercase()
                                val isFollowing = globalFollowed.contains(key) || followedHandles.contains(key)
                                SearchPersonRow(
                                    user = user,
                                    isFollowing = isFollowing,
                                    onFollow = {
                                        val wasFollowing = isFollowing
                                        followedHandles = if (wasFollowing) followedHandles - key else followedHandles + key
                                        if (KruzSupabaseClient.isSignedIn) {
                                            scope.launch {
                                                val res = KruzSupabaseClient.toggleFollow(user.handle)
                                                val body = res.getOrNull()
                                                if (res.isFailure || body == null) {
                                                    followedHandles = if (wasFollowing) followedHandles + key else followedHandles - key
                                                    onToast("Could not update follow")
                                                } else {
                                                    val nowFollowing = body.optBoolean("following", !wasFollowing)
                                                    followedHandles = if (nowFollowing) followedHandles + key else followedHandles - key
                                                }
                                            }
                                        }
                                    },
                                    onClick = {
                                        recordHistoryEntry(
                                            rawQuery = user.name,
                                            resultType = "profile",
                                            targetHandle = user.handle,
                                            targetLabel = user.name,
                                            targetAvatarUrl = user.avatarUrl,
                                        )
                                        onOpenProfile(user.handle)
                                    },
                                )
                            }
                        }

                        // COMMUNITIES section (Top or Squads tab)
                        if ((activeTab == 0 || activeTab == 3) && matchedCommunities.isNotEmpty()) {
                            item(key = "comms-hdr") {
                                SearchSectionTitle("Communities", null) {}
                            }
                            items(matchedCommunities, key = { "cm-${it.id}" }) { comm ->
                                val isJoined = comm.joined
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(p.bgSubtle)
                                        .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp))
                                        .clickable { onOpenCommunity(comm.id) }
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    KruzAvatar(comm.mono, comm.bgHex, comm.avatarRes, avatarUrl = comm.avatarUrl, size = 38.dp)
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                        Text(comm.name, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                        Text("${comm.title} · ${comm.members} ${if (comm.membersCount == 1) "member" else "members"}", color = p.inkMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text(
                                        if (isJoined) "Open" else "View",
                                        color = p.btnSolidInk,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(p.btnSolidBg)
                                            .clickable { onOpenCommunity(comm.id) }
                                            .padding(horizontal = 13.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }

                        // PUBLIC GROUPS section (Top or Squads tab)
                        if ((activeTab == 0 || activeTab == 3) && matchedGroups.isNotEmpty()) {
                            item(key = "groups-hdr") {
                                SearchSectionTitle("Groups", null) {}
                            }
                            items(matchedGroups, key = { "gp-${it.id}" }) { grp ->
                                val isJoined = joinedGroups.contains(grp.id)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(p.bgSubtle)
                                        .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp))
                                        .clickable {
                                            joinedGroups = joinedGroups + grp.id
                                            onJoinPublicGroup(grp.id, grp.title)
                                        }
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    KruzAvatar(grp.mono, grp.bgHex, null, avatarUrl = grp.avatarUrl, isSquare = true, size = 38.dp)
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                        Text(grp.title, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${grp.members} members · ${grp.desc}", color = p.inkMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text(
                                        if (isJoined) "Open" else "Join",
                                        color = if (isJoined) p.inkSecondary else p.btnSolidInk,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (isJoined) p.bgCard else p.btnSolidBg)
                                            .clickable {
                                                joinedGroups = joinedGroups + grp.id
                                                onJoinPublicGroup(grp.id, grp.title)
                                            }
                                            .padding(horizontal = 13.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }

                        // REELS section (Top or Reels tab)
                        if ((activeTab == 0 || activeTab == 2) && matchedReels.isNotEmpty()) {
                            item(key = "reels-hdr") {
                                SearchSectionTitle("Reels", if (activeTab == 0) "See all" else null) { activeTab = 2 }
                            }
                            item(key = "reels-grid") {
                                ReelSearchGrid(
                                    reels = if (activeTab == 0) matchedReels.take(2) else matchedReels,
                                    onOpenReel = onOpenReel,
                                )
                            }
                        }

                        // POSTS section (Top or Posts tab)
                        if ((activeTab == 0 || activeTab == 1) && matchedPosts.isNotEmpty()) {
                            item(key = "posts-hdr") {
                                SearchSectionTitle("Posts", if (activeTab == 0) "See all" else null) { activeTab = 1 }
                            }
                            val list = if (activeTab == 0) matchedPosts.take(3) else matchedPosts
                            items(list, key = { "sp-${it.id}" }) { post ->
                                KruzPulsePostCard(
                                    post = post,
                                    currentUserHandle = currentUserHandle,
                                    onOpenPost = onOpenPost,
                                    onOpenQuotedPost = onOpenQuotedPost,
                                    onOpenProfile = onOpenProfile,
                                    onSearchHashtag = { selectQuery(it) },
                                    onOpenCommunity = onOpenCommunity,
                                    onToggleLike = onToggleLikePulse,
                                    onOpenRepostMenu = onOpenRepostMenuPulse,
                                    onToggleBookmark = onToggleBookmarkPulse,
                                    onOpenPostMarket = onOpenPostMarketPulse,
                                    onOpenShareSheet = onOpenShareSheetPulse,
                                    onVotePoll = onVotePollPulse,
                                )
                            }
                        }

                        // SQUAD THREADS section (Top or Squads tab)
                        if ((activeTab == 0 || activeTab == 3) && matchedThreads.isNotEmpty()) {
                            item(key = "threads-hdr") {
                                SearchSectionTitle("Discussions", if (activeTab == 0) "See all" else null) { activeTab = 3 }
                            }
                            val tList = if (activeTab == 0) matchedThreads.take(2) else matchedThreads
                            items(tList, key = { "st-${it.id}" }) { sq ->
                                KruzSquadPostCard(
                                    item = sq,
                                    communities = communities,
                                    showJoinButton = true,
                                    canOpenCrosspostSource = sq.crosspostSourceId != null && threads.any { it.id == sq.crosspostSourceId },
                                    onOpenPost = onOpenSquad,
                                    onOpenCommunity = onOpenCommunity,
                                    onOpenProfile = onOpenProfile,
                                    onSearchHashtag = { selectQuery(it) },
                                    onToggleJoin = onToggleJoinSquad,
                                    onVote = onVoteSquad,
                                    onOpenRepostMenu = onOpenRepostMenuSquad,
                                    onOpenPostMarket = onOpenPostMarketSquad,
                                    onOpenShareSheet = onOpenShareSheetSquad,
                                )
                            }
                        }
                    }
                }
            }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
        val isTwoPane = maxWidth >= 720.dp || layout.posture == KruzPosture.BOOK
        if (isTwoPane) {
            KruzTwoPaneLayout(
                pane1Weight = 0.36f,
                minPane1Width = 280.dp,
                maxPane1Width = 390.dp,
                pane1 = {
                    Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
                        searchHeader(false)
                        LazyColumn(
                            modifier = Modifier.weight(1f).padding(horizontal = 14.dp),
                            contentPadding = PaddingValues(vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            item {
                                Text("CATEGORIES", color = p.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp)
                            }
                            items(tabs.size) { idx ->
                                val active = activeTab == idx
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (active) p.bgCard else Color.Transparent)
                                        .clickable { activeTab = idx }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        tabs[idx],
                                        color = if (active) p.inkPrimary else p.inkSecondary,
                                        fontSize = 14.sp,
                                        fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    )
                                    if (active) Box(Modifier.size(7.dp).clip(CircleShape).background(p.brand))
                                }
                            }
                            if (liveTrends.isNotEmpty()) {
                                item {
                                    Spacer(Modifier.height(6.dp))
                                    Text("TRENDING NOW", color = p.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp)
                                }
                                items(liveTrends, key = { "side-tr-${it.topic}" }) { tr ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(p.bgSubtle)
                                            .clickable { selectQuery(tr.topic) }
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(tr.topic, color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                        Text(tr.count, color = p.inkMuted, fontSize = 11.5.sp)
                                    }
                                }
                            }
                        }
                    }
                },
                pane2 = {
                    Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                        searchBody(Modifier.weight(1f).fillMaxWidth())
                    }
                },
            )
        } else {
            com.kruz.app.ui.components.KruzCenteredFeedContainer(modifier = Modifier.fillMaxSize(), maxWidth = 680.dp) {
                Column(modifier = Modifier.fillMaxSize()) {
                    searchHeader(true)
                    searchBody(Modifier.weight(1f).fillMaxWidth())
                }
            }
        }

        if (showFilterSheet) {
            KruzDraggableSheet(
                defaultHeightFraction = null,
                allowExpand = false,
                scrimMaxAlpha = 0.56f,
                sheetBg = p.sheetBg,
                onDismiss = { showFilterSheet = false },
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text("Filter search", color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Campus", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("All", "UNILAG", "OAU", "UI", "ABU").forEach { c ->
                                val active = filterCampus == c
                                Text(
                                    c,
                                    color = if (active) p.btnSolidInk else p.inkSecondary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (active) p.btnSolidBg else p.bgCard)
                                        .clickable { filterCampus = c }
                                        .padding(horizontal = 13.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Sort posts by", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Relevant", "Latest").forEach { s ->
                                val active = sortBy == s
                                Text(
                                    s,
                                    color = if (active) p.btnSolidInk else p.inkSecondary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (active) p.btnSolidBg else p.bgCard)
                                        .clickable { sortBy = s }
                                        .padding(horizontal = 14.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .clip(CircleShape)
                            .background(p.btnSolidBg)
                            .clickable { showFilterSheet = false },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Apply filters", color = p.btnSolidInk, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchSectionTitle(title: String, action: String?, onAction: () -> Unit) {
    val p = LocalKruzPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold)
        if (action != null) {
            Text(action, color = p.brand, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable(onClick = onAction))
        }
    }
}

@Composable
private fun SearchPersonRow(
    user: SearchPersonItem,
    isFollowing: Boolean,
    onFollow: () -> Unit,
    onClick: () -> Unit,
) {
    val p = LocalKruzPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        KruzAvatar(user.name.take(2), 0xFF2E323B, null, avatarUrl = user.avatarUrl, size = 40.dp, isSquare = user.isOrg)
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(user.name, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                if (user.verified) VerifiedBadge(size = 13.dp, isOrg = user.isOrg, isGov = user.isGov)
                if (!user.affiliatedOrg.isNullOrBlank()) KruzAffiliateBadge(orgName = user.affiliatedOrg, avatarUrl = user.affiliatedOrgAvatarUrl, size = 13.dp)
            }
            Text("@${user.handle}", color = p.inkMuted, fontSize = 12.5.sp)
        }
        Text(
            if (isFollowing) "Following" else "Follow",
            color = if (isFollowing) p.inkSecondary else p.btnSolidInk,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(CircleShape)
                .background(if (isFollowing) p.bgCard else p.btnSolidBg)
                .clickable(onClick = onFollow)
                .padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun ReelSearchGrid(
    reels: List<ReelCardItem>,
    onOpenReel: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
    val cols = (maxWidth / 170.dp).toInt().coerceIn(2, 4)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        reels.chunked(cols).forEach { pair ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { reel ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(9f / 13f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(reel.backdropHex))
                            .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp))
                            .clickable { onOpenReel(reel.id) },
                    ) {
                        com.kruz.app.ui.components.KruzMediaImage(
                            resId = reel.posterRes,
                            url = reel.thumbnailUrl ?: reel.posterUrl ?: reel.videoUrl,
                            contentDescription = reel.caption,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(100.dp)
                                .align(Alignment.BottomCenter)
                                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xD9000000)))),
                        )
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                                .clip(CircleShape)
                                .background(Color(0x99000000))
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(KruzIcons.PlayFill, contentDescription = null, tint = Color.White, modifier = Modifier.size(10.dp))
                            Text(fmtCompact(reel.likes), color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        }
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 9.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(reel.caption, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp)
                                Text("@${reel.creatorHandle}", color = Color.White.copy(alpha = 0.78f), fontSize = 10.5.sp, fontWeight = FontWeight.Medium)
                            }
                            if (reel.timeAgo.isNotBlank()) {
                                Text(
                                    reel.timeAgo,
                                    color = Color.White.copy(alpha = 0.9f),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0x99000000))
                                        .padding(horizontal = 5.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
                repeat((cols - pair.size).coerceAtLeast(0)) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    }
}
