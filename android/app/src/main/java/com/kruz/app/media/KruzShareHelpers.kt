package com.kruz.app.media

import androidx.compose.runtime.Immutable

@Immutable
data class SharedCommentPayload(
    val parentPostId: String,
    val parentPostKind: String, // "pulse" | "squad" | "reel"
    val commentId: String,
    val authorName: String,
    val authorHandle: String,
    val authorAvatarUrl: String? = null,
    val authorIsSquare: Boolean = false,
    val authorVerified: Boolean = false,
    val authorIsGov: Boolean = false,
    val authorAffiliatedOrg: String? = null,
    val authorAffiliatedOrgAvatarUrl: String? = null,
    val body: String,
)
