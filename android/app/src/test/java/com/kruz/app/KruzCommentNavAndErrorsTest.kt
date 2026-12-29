package com.kruz.app

import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.model.PulseReplyItem
import com.kruz.app.model.QuotedPostSnapshot
import com.kruz.app.model.ReelCommentItem
import com.kruz.app.model.SquadCommentItem
import com.kruz.app.model.appendReelReplyTree
import com.kruz.app.model.assemblePulseReplyTree
import com.kruz.app.model.assembleReelCommentTree
import com.kruz.app.model.assembleSquadCommentTree
import com.kruz.app.model.findReelCommentParentId
import com.kruz.app.model.findSquadCommentAncestorIds
import com.kruz.app.model.findTopLevelSquadCommentIndex
import com.kruz.app.model.removePulseReplyTree
import com.kruz.app.model.removeReelCommentTree
import com.kruz.app.model.removeSquadCommentTree
import com.kruz.app.model.resolveQuotedPostTarget
import com.kruz.app.util.KruzErrorFormatter
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class KruzCommentNavAndErrorsTest {

    @Test
    fun errorFormatterBlocksRawPostgresTriggerErrors() {
        val raw = "record \"new\" has no field \"sender_id\""
        val friendly = KruzErrorFormatter.friendly(raw, "Could not create Space. Please try again.")
        assertEquals("Could not create Space. Please try again.", friendly)
        assertFalse(friendly.contains("sender_id", ignoreCase = true))
        assertFalse(friendly.contains("record", ignoreCase = true))

        val colErr = KruzErrorFormatter.friendly("column \"foo\" does not exist", "Fallback")
        assertEquals("Fallback", colErr)

        val userErr = KruzErrorFormatter.friendly("Your account is suspended and cannot perform this action", "Fallback")
        assertTrue(userErr.contains("suspended", ignoreCase = true))
    }

    @Test
    fun resolveQuotedPostTargetHandlesPulseSquadReelAndPlainPosts() {
        val base = QuotedPostSnapshot(
            id = "c-100",
            authorName = "Ada",
            handle = "ada",
            campus = "FUTA",
            initials = "A",
            accentHex = 0xFF2E323B,
            body = "Nice take",
            isComment = true,
            parentPostId = "p-200",
            parentPostKind = "pulse",
        )
        val pulseTarget = resolveQuotedPostTarget(base)
        assertEquals("p-200", pulseTarget.postId)
        assertEquals("c-100", pulseTarget.commentId)
        assertEquals("pulse", pulseTarget.postKind)

        val squadTarget = resolveQuotedPostTarget(
            base.copy(parentPostKind = "squad", parentCommunitySlug = "k/tech"),
        )
        assertEquals("p-200", squadTarget.postId)
        assertEquals("c-100", squadTarget.commentId)
        assertEquals("squad", squadTarget.postKind)
        assertEquals("k/tech", squadTarget.communitySlug)

        val reelTarget = resolveQuotedPostTarget(base.copy(parentPostKind = "reel"))
        assertEquals("p-200", reelTarget.postId)
        assertEquals("c-100", reelTarget.commentId)
        assertEquals("reel", reelTarget.postKind)

        val plainPostTarget = resolveQuotedPostTarget(
            base.copy(id = "p-999", isComment = false, parentPostId = null, parentPostKind = null),
        )
        assertEquals("p-999", plainPostTarget.postId)
        assertNull(plainPostTarget.commentId)
    }

    @Test
    fun reelAndSquadCommentHierarchyHelpersFindNestedTargets() {
        val reelComments = listOf(
            ReelCommentItem(
                id = "rc-1",
                user = "ada",
                initials = "A",
                accentHex = 0xFF2E323B,
                text = "top",
                timeAgo = "1m",
                likes = 0,
                replies = listOf(
                    ReelCommentItem(
                        id = "rc-1-child",
                        user = "chidi",
                        initials = "C",
                        accentHex = 0xFF2E323B,
                        text = "nested",
                        timeAgo = "now",
                        likes = 0,
                    ),
                ),
            ),
        )
        assertNull(findReelCommentParentId(reelComments, "rc-1"))
        assertEquals("rc-1", findReelCommentParentId(reelComments, "rc-1-child"))
        assertNull(findReelCommentParentId(reelComments, "missing"))

        val grandChild = SquadCommentItem(id = "sc-3", author = "u3", campus = "FUTA", timeAgo = "now", body = "leaf", score = 1)
        val child = SquadCommentItem(id = "sc-2", author = "u2", campus = "FUTA", timeAgo = "1m", body = "mid", score = 2, children = listOf(grandChild))
        val root0 = SquadCommentItem(id = "sc-0", author = "u0", campus = "FUTA", timeAgo = "5m", body = "other", score = 1)
        val root1 = SquadCommentItem(id = "sc-1", author = "u1", campus = "FUTA", timeAgo = "2m", body = "root", score = 3, children = listOf(child))
        val list = listOf(root0, root1)

        assertEquals(setOf("sc-1", "sc-2"), findSquadCommentAncestorIds(list, "sc-3"))
        assertEquals(1, findTopLevelSquadCommentIndex(list, "sc-3"))
        assertEquals(0, findTopLevelSquadCommentIndex(list, "sc-0"))
        assertEquals(-1, findTopLevelSquadCommentIndex(list, "missing"))
    }

    @Test
    fun commentTreeAssemblersNestRepliesAndHandleOrphansAndCycles() {
        fun pr(id: String, body: String) = PulseReplyItem(
            id = id, authorId = "u1", authorName = "Ada", handle = "ada",
            initials = "A", accentHex = 0xFF2E323B, verified = false,
            timeAgo = "now", body = body, likes = 0,
        )
        val pTree = assemblePulseReplyTree(
            listOf(
                null to pr("p1", "root"),
                "p1" to pr("p2", "child"),
                "p2" to pr("p3", "grandchild"),
                "missing" to pr("p4", "orphan root"),
            ),
        )
        assertEquals(2, pTree.size)
        assertEquals("p1", pTree[0].id)
        assertEquals(1, pTree[0].replies.size)
        assertEquals("p3", pTree[0].replies[0].replies[0].id)
        assertEquals("p4", pTree[1].id)

        val (afterPRemove, pRemoved) = removePulseReplyTree(pTree, "p2")
        assertEquals(2, pRemoved)
        assertTrue(afterPRemove[0].replies.isEmpty())

        fun sc(id: String, body: String) = SquadCommentItem(
            id = id, authorId = "u1", author = "ada", campus = "FUTA", timeAgo = "now", body = body, score = 1,
        )
        val sTree = assembleSquadCommentTree(
            listOf(
                null to sc("s1", "root"),
                "s1" to sc("s2", "child"),
                "s2" to sc("s3", "grandchild"),
            ),
        )
        assertEquals(1, sTree.size)
        assertEquals("s3", sTree[0].children[0].children[0].id)
        val (afterSRemove, sRemoved) = removeSquadCommentTree(sTree, "s1")
        assertEquals(3, sRemoved)
        assertTrue(afterSRemove.isEmpty())

        fun rc(id: String, text: String) = ReelCommentItem(
            id = id, authorId = "u1", user = "ada", initials = "A", accentHex = 0xFF2E323B, text = text, timeAgo = "now", likes = 0,
        )
        val rTree = assembleReelCommentTree(
            listOf(
                null to rc("r1", "root"),
                "r1" to rc("r2", "reply1"),
                "r2" to rc("r3", "reply-to-reply"),
            ),
        )
        assertEquals(1, rTree.size)
        assertEquals(listOf("r2", "r3"), rTree[0].replies.map { it.id })
        val rAppended = appendReelReplyTree(rTree, "r3", rc("r4", "deep reply"))
        assertEquals(listOf("r2", "r3", "r4"), rAppended[0].replies.map { it.id })
        val (afterRRemove, rRemoved) = removeReelCommentTree(rAppended, "r1")
        assertEquals(4, rRemoved)
        assertTrue(afterRRemove.isEmpty())
    }

    @Test
    fun isCommentDeleteConfirmedHandlesIntegerAndBooleanPayloads() {
        assertTrue(KruzSupabaseClient.isCommentDeleteConfirmed(Result.success(JSONObject().put("ok", true).put("deleted", 1))))
        assertFalse(KruzSupabaseClient.isCommentDeleteConfirmed(Result.success(JSONObject().put("ok", true).put("deleted", 0))))
        assertTrue(KruzSupabaseClient.isCommentDeleteConfirmed(Result.success(JSONObject().put("ok", true).put("deleted", true))))
        assertFalse(KruzSupabaseClient.isCommentDeleteConfirmed(Result.success(JSONObject().put("ok", true).put("deleted", false))))
        assertFalse(KruzSupabaseClient.isCommentDeleteConfirmed(Result.failure(RuntimeException("network"))))
    }
}
