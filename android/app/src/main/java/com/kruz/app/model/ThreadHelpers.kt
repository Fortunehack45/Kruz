package com.kruz.app.model

/**
 * Pure helpers for real X-style multi-post threads stored as linked `posts` rows
 * (`parent_post_id`, `thread_root_id`, `thread_position`).
 * Completely separate from `post_comments` / `PulsePostItem.replies`.
 */

fun assemblePulseThreads(rawPosts: List<PulsePostItem>): List<PulsePostItem> {
    if (rawPosts.isEmpty()) return emptyList()
    val byId = LinkedHashMap<String, PulsePostItem>(rawPosts.size)
    rawPosts.forEach { byId[it.id] = it }

    val childrenByRoot = LinkedHashMap<String, MutableList<Pair<Int, PulsePostItem>>>()
    val attachedChildIds = HashSet<String>()

    // Iterate in reverse so equal threadPosition ties keep oldest child first (feed is newest-first)
    for (idx in rawPosts.indices.reversed()) {
        val post = rawPosts[idx]
        val rootKey = post.threadRootId?.takeIf { it.isNotBlank() }
            ?: post.parentPostId?.takeIf { it.isNotBlank() }
            ?: continue
        if (rootKey == post.id) continue
        val root = byId[rootKey] ?: continue
        // Only chain consecutive posts written by the same author
        if (!root.handle.equals(post.handle, ignoreCase = true)) continue
        childrenByRoot.getOrPut(rootKey) { mutableListOf() }.add(post.threadPosition to post)
        attachedChildIds.add(post.id)
    }

    return buildList {
        for (post in rawPosts) {
            if (post.id in attachedChildIds) continue
            val kids = childrenByRoot[post.id]
            if (kids.isNullOrEmpty()) {
                add(post.copy(threadChildren = emptyList()))
            } else {
                val sortedKids = kids
                    .withIndex()
                    .sortedWith(compareBy({ it.value.first }, { it.index }))
                    .map { it.value.second.copy(threadChildren = emptyList()) }
                add(post.copy(threadChildren = sortedKids))
            }
        }
    }
}

fun updatePulseOrThreadChild(
    posts: List<PulsePostItem>,
    targetId: String,
    transform: (PulsePostItem) -> PulsePostItem,
): List<PulsePostItem> = posts.map { post ->
    val updatedSelf = if (post.id == targetId) transform(post) else post
    if (updatedSelf.threadChildren.isEmpty()) {
        updatedSelf
    } else {
        var changed = false
        val nextKids = updatedSelf.threadChildren.map { child ->
            if (child.id == targetId) {
                changed = true
                transform(child)
            } else child
        }
        if (changed) updatedSelf.copy(threadChildren = nextKids) else updatedSelf
    }
}

fun findPulseOrThreadChild(
    posts: List<PulsePostItem>,
    targetId: String,
): PulsePostItem? {
    for (post in posts) {
        if (post.id == targetId) return post
        post.threadChildren.firstOrNull { it.id == targetId }?.let { return it }
    }
    return null
}

fun findThreadRootForPost(
    posts: List<PulsePostItem>,
    postId: String,
): PulsePostItem? {
    for (post in posts) {
        if (post.id == postId) return post
        if (post.threadChildren.any { it.id == postId }) return post
    }
    return null
}

fun removePulseOrThreadChild(
    posts: List<PulsePostItem>,
    targetId: String,
): List<PulsePostItem> = buildList {
    for (post in posts) {
        if (post.id == targetId) continue
        if (post.threadChildren.any { it.id == targetId }) {
            add(post.copy(threadChildren = post.threadChildren.filterNot { it.id == targetId }))
        } else {
            add(post)
        }
    }
}

/** Normalized deep-link destination for quoted/reposted posts and comments. */
data class CommentNavTarget(
    val postId: String,
    val commentId: String? = null,
    val postKind: String? = null,
    val communitySlug: String? = null,
)

fun resolveQuotedPostTarget(quote: QuotedPostSnapshot): CommentNavTarget {
    val cleanParent = quote.parentPostId?.takeIf { it.isNotBlank() }
    val cleanKind = quote.parentPostKind?.trim()?.lowercase()?.takeIf { it in setOf("pulse", "squad", "reel") }
    return if (quote.isComment && cleanParent != null) {
        CommentNavTarget(
            postId = cleanParent,
            commentId = quote.id.takeIf { it.isNotBlank() },
            postKind = cleanKind,
            communitySlug = quote.parentCommunitySlug?.takeIf { it.isNotBlank() },
        )
    } else {
        CommentNavTarget(
            postId = cleanParent ?: quote.id,
            commentId = if (quote.isComment) quote.id.takeIf { it.isNotBlank() } else null,
            postKind = cleanKind,
            communitySlug = quote.parentCommunitySlug?.takeIf { it.isNotBlank() },
        )
    }
}

fun findReelCommentParentId(
    comments: List<ReelCommentItem>,
    targetCommentId: String,
): String? {
    if (targetCommentId.isBlank()) return null
    for (c in comments) {
        if (c.id == targetCommentId) return null
        if (c.replies.any { it.id == targetCommentId }) return c.id
    }
    return null
}

fun findSquadCommentAncestorIds(
    comments: List<SquadCommentItem>,
    targetCommentId: String,
): Set<String> {
    if (targetCommentId.isBlank()) return emptySet()
    fun dfs(node: SquadCommentItem, path: List<String>): Set<String>? {
        if (node.id == targetCommentId) return path.toSet()
        for (child in node.children) {
            dfs(child, path + node.id)?.let { return it }
        }
        return null
    }
    for (root in comments) {
        dfs(root, emptyList())?.let { return it }
    }
    return emptySet()
}

fun findTopLevelSquadCommentIndex(
    comments: List<SquadCommentItem>,
    targetCommentId: String,
): Int {
    if (targetCommentId.isBlank()) return -1
    fun contains(node: SquadCommentItem): Boolean =
        node.id == targetCommentId || node.children.any { contains(it) }
    return comments.indexOfFirst { contains(it) }
}

/**
 * Cycle-safe, orphan-safe tree assembler for Pulse replies using `parent_comment_id`.
 * Any reply whose parent is missing from the fetched batch falls back cleanly to a root item.
 */
fun assemblePulseReplyTree(
    rows: List<Pair<String?, PulseReplyItem>>,
): List<PulseReplyItem> {
    if (rows.isEmpty()) return emptyList()
    val byId = LinkedHashMap<String, PulseReplyItem>(rows.size)
    val childrenByParent = LinkedHashMap<String, MutableList<String>>()
    val roots = mutableListOf<String>()

    for ((_, item) in rows) {
        if (item.id.isNotBlank()) byId[item.id] = item
    }
    for ((rawParent, item) in rows) {
        if (item.id.isBlank()) continue
        val pid = rawParent?.trim()?.takeIf { it.isNotEmpty() }
        if (pid == null || pid == item.id || !byId.containsKey(pid)) {
            roots.add(item.id)
        } else {
            childrenByParent.getOrPut(pid) { mutableListOf() }.add(item.id)
        }
    }

    val visited = HashSet<String>()
    fun build(id: String): PulseReplyItem? {
        if (!visited.add(id)) return null
        val base = byId[id] ?: return null
        val kids = childrenByParent[id].orEmpty().mapNotNull { build(it) }
        return base.copy(replies = kids)
    }

    val out = roots.mapNotNull { build(it) }.toMutableList()
    for (id in byId.keys) {
        if (id !in visited) {
            build(id)?.let { out.add(it) }
        }
    }
    return out
}

/**
 * Cycle-safe, orphan-safe tree assembler for Squad comments using `parent_comment_id`.
 */
fun assembleSquadCommentTree(
    rows: List<Pair<String?, SquadCommentItem>>,
): List<SquadCommentItem> {
    if (rows.isEmpty()) return emptyList()
    val byId = LinkedHashMap<String, SquadCommentItem>(rows.size)
    val childrenByParent = LinkedHashMap<String, MutableList<String>>()
    val roots = mutableListOf<String>()

    for ((_, item) in rows) {
        if (item.id.isNotBlank()) byId[item.id] = item
    }
    for ((rawParent, item) in rows) {
        if (item.id.isBlank()) continue
        val pid = rawParent?.trim()?.takeIf { it.isNotEmpty() }
        if (pid == null || pid == item.id || !byId.containsKey(pid)) {
            roots.add(item.id)
        } else {
            childrenByParent.getOrPut(pid) { mutableListOf() }.add(item.id)
        }
    }

    val visited = HashSet<String>()
    fun build(id: String): SquadCommentItem? {
        if (!visited.add(id)) return null
        val base = byId[id] ?: return null
        val kids = childrenByParent[id].orEmpty().mapNotNull { build(it) }
        return base.copy(children = kids)
    }

    val out = roots.mapNotNull { build(it) }.toMutableList()
    for (id in byId.keys) {
        if (id !in visited) {
            build(id)?.let { out.add(it) }
        }
    }
    return out
}

/**
 * 2-level TikTok-style assembler for Reel comments: walks up `parent_comment_id`
 * so replies-to-replies stay chronologically attached under their top-level root comment
 * instead of disappearing or showing up as top-level comments.
 */
fun assembleReelCommentTree(
    rows: List<Pair<String?, ReelCommentItem>>,
): List<ReelCommentItem> {
    if (rows.isEmpty()) return emptyList()
    val byId = LinkedHashMap<String, ReelCommentItem>(rows.size)
    val parentById = HashMap<String, String?>()

    for ((rawParent, item) in rows) {
        if (item.id.isBlank()) continue
        byId[item.id] = item
        parentById[item.id] = rawParent?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun resolveRoot(id: String): String {
        var cur = id
        val seen = HashSet<String>()
        while (seen.add(cur)) {
            val pid = parentById[cur] ?: return cur
            if (pid == cur || !byId.containsKey(pid)) return cur
            cur = pid
        }
        return cur
    }

    val topIds = mutableListOf<String>()
    val repliesByRoot = LinkedHashMap<String, MutableList<ReelCommentItem>>()
    for ((_, item) in rows) {
        if (item.id.isBlank()) continue
        val rootId = resolveRoot(item.id)
        if (rootId == item.id) {
            topIds.add(item.id)
        } else {
            repliesByRoot.getOrPut(rootId) { mutableListOf() }.add(item.copy(replies = emptyList()))
        }
    }

    return topIds.mapNotNull { id ->
        byId[id]?.copy(replies = repliesByRoot[id].orEmpty())
    }
}

fun appendReelReplyTree(
    list: List<ReelCommentItem>,
    parentId: String,
    entry: ReelCommentItem,
): List<ReelCommentItem> = list.map { c ->
    if (c.id == parentId || c.replies.any { it.id == parentId }) {
        c.copy(replies = c.replies + entry)
    } else {
        c
    }
}

fun countPulseReplies(list: List<PulseReplyItem>): Int =
    list.sumOf { 1 + countPulseReplies(it.replies) }

fun countAllSquadComments(list: List<SquadCommentItem>): Int =
    list.sumOf { 1 + countAllSquadComments(it.children) }

fun countAllReelComments(list: List<ReelCommentItem>): Int =
    list.sumOf { 1 + countAllReelComments(it.replies) }

fun removePulseReplyTree(
    list: List<PulseReplyItem>,
    targetId: String,
): Pair<List<PulseReplyItem>, Int> {
    var removed = 0
    val next = buildList {
        for (item in list) {
            if (item.id == targetId) {
                removed += 1 + countPulseReplies(item.replies)
            } else if (item.replies.isNotEmpty()) {
                val (kids, subRemoved) = removePulseReplyTree(item.replies, targetId)
                removed += subRemoved
                add(if (subRemoved > 0) item.copy(replies = kids) else item)
            } else {
                add(item)
            }
        }
    }
    return next to removed
}

fun removeSquadCommentTree(
    list: List<SquadCommentItem>,
    targetId: String,
): Pair<List<SquadCommentItem>, Int> {
    var removed = 0
    val next = buildList {
        for (item in list) {
            if (item.id == targetId) {
                removed += 1 + countAllSquadComments(item.children)
            } else if (item.children.isNotEmpty()) {
                val (kids, subRemoved) = removeSquadCommentTree(item.children, targetId)
                removed += subRemoved
                add(if (subRemoved > 0) item.copy(children = kids) else item)
            } else {
                add(item)
            }
        }
    }
    return next to removed
}

fun removeReelCommentTree(
    list: List<ReelCommentItem>,
    targetId: String,
): Pair<List<ReelCommentItem>, Int> {
    var removed = 0
    val next = buildList {
        for (item in list) {
            if (item.id == targetId) {
                removed += 1 + countAllReelComments(item.replies)
            } else if (item.replies.isNotEmpty()) {
                val (kids, subRemoved) = removeReelCommentTree(item.replies, targetId)
                removed += subRemoved
                add(if (subRemoved > 0) item.copy(replies = kids) else item)
            } else {
                add(item)
            }
        }
    }
    return next to removed
}
