package com.kruz.app

import com.kruz.app.model.PulseReplyItem
import com.kruz.app.ui.screens.MAX_WHO_TO_FOLLOW
import com.kruz.app.ui.screens.PINNED_WHO_TO_FOLLOW_ID
import com.kruz.app.ui.screens.nextSquadVote
import com.kruz.app.ui.screens.orderWhoToFollow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class KruzVoteAndWhoToFollowTest {

    private data class Candidate(val id: String, val handle: String, val featured: Boolean = false)

    @Test
    fun nextSquadVoteAlwaysStepsByExactlyOne() {
        // Specifically verify downvoting an upvoted post (score 3) goes 3 -> 2 (delta -1), never 3 -> 1 (delta -2)
        assertEquals(0, nextSquadVote(currentVote = 1, direction = -1))
        assertEquals(-1, nextSquadVote(currentVote = 0, direction = -1))
        assertEquals(0, nextSquadVote(currentVote = -1, direction = 1))
        assertEquals(1, nextSquadVote(currentVote = 0, direction = 1))
        assertEquals(0, nextSquadVote(currentVote = 1, direction = 1))
        assertEquals(0, nextSquadVote(currentVote = -1, direction = -1))

        for (cur in listOf(-1, 0, 1)) {
            for (dir in listOf(-1, 1)) {
                val next = nextSquadVote(cur, dir)
                assertEquals(
                    "Transition ($cur, $dir) -> $next must change score by 1",
                    1,
                    abs(next - cur),
                )
            }
        }
    }

    @Test
    fun orderWhoToFollowShowsAllWhenUnderOrEqualToTenAndPinsFortuneFirst() {
        val users = listOf(
            Candidate("u1", "alpha"),
            Candidate("u2", "beta"),
            Candidate(PINNED_WHO_TO_FOLLOW_ID, "fortune"),
            Candidate("u3", "gamma"),
            Candidate("u4", "delta"),
        )
        val result = orderWhoToFollow(
            items = users,
            maxCount = MAX_WHO_TO_FOLLOW,
            idOf = { it.id },
            handleOf = { it.handle },
            isFeatured = { it.featured },
        )
        assertEquals(5, result.size)
        assertEquals(PINNED_WHO_TO_FOLLOW_ID, result.first().id)
    }

    @Test
    fun orderWhoToFollowCapsAtTenPinsFortuneAndShufflesRemainingWhenOverTen() {
        val users = (1..14).map { Candidate("u$it", "user$it") } +
            listOf(Candidate(PINNED_WHO_TO_FOLLOW_ID, "fortune"))

        val firstRun = orderWhoToFollow(
            items = users,
            maxCount = MAX_WHO_TO_FOLLOW,
            idOf = { it.id },
            handleOf = { it.handle },
            isFeatured = { it.featured },
            rng = Random(42),
        )
        val secondRun = orderWhoToFollow(
            items = users,
            maxCount = MAX_WHO_TO_FOLLOW,
            idOf = { it.id },
            handleOf = { it.handle },
            isFeatured = { it.featured },
            rng = Random(99),
        )

        assertEquals(10, firstRun.size)
        assertEquals(10, secondRun.size)
        assertEquals(PINNED_WHO_TO_FOLLOW_ID, firstRun.first().id)
        assertEquals(PINNED_WHO_TO_FOLLOW_ID, secondRun.first().id)
        assertTrue(firstRun.drop(1).map { it.handle }.distinct().size == 9)
        assertNotEquals(
            firstRun.drop(1).map { it.handle },
            secondRun.drop(1).map { it.handle },
        )
    }

    @Test
    fun pulseReplyDefaultViewsIsZeroNotFake120() {
        val reply = PulseReplyItem(
            id = "r1",
            authorName = "Test",
            handle = "test",
            initials = "T",
            accentHex = 0xFFFF4F04L,
            verified = false,
            timeAgo = "now",
            body = "hello",
            likes = 0,
        )
        assertEquals(0, reply.views)
    }
}
