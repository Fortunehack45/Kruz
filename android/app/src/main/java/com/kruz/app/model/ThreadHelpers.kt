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
