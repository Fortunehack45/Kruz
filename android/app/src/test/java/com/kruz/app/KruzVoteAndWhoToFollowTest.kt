package com.kruz.app

import com.kruz.app.model.PulseReplyItem
import com.kruz.app.ui.screens.MAX_WHO_TO_FOLLOW
import com.kruz.app.ui.screens.PINNED_WHO_TO_FOLLOW_ID
import com.kruz.app.ui.screens.applySilentSquadVote
import com.kruz.app.ui.screens.nextSquadVote
import com.kruz.app.ui.screens.orderWhoToFollow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class KruzVoteAndWhoToFollowTest {

    private data class Candidate(val id: String, val handle: String, val featured: Boolean = false)

    @Test
    fun applySilentSquadVoteKeepsDisplayedUpvotesCleanAndWeightsDownvoteOneToOne() {
        // Neutral (2 up, 0 down) -> Upvote (+1) => displayed 3, net 3
        val up = applySilentSquadVote(upvotes = 2, downvotes = 0, currentVote = 0, direction = 1)
        assertEquals(1, up.vote)
        assertEquals(3, up.upvotes)
        assertEquals(0, up.downvotes)
        assertEquals(3, up.netScore)

        // Upvoted (3 up, 0 down) -> Downvote (-1) in 1 tap => purple (-1), displayed 2 (NOT 1!), net 1
        val switchDown = applySilentSquadVote(upvotes = 3, downvotes = 0, currentVote = 1, direction = -1)
        assertEquals(-1, switchDown.vote)
        assertEquals(2, switchDown.upvotes)
        assertEquals(1, switchDown.downvotes)
        assertEquals(1, switchDown.netScore)

        // Neutral (2 up, 0 down) -> Downvote (-1) => silent purple (-1), displayed stays 2, net drops to 1
        val silentDown = applySilentSquadVote(upvotes = 2, downvotes = 0, currentVote = 0, direction = -1)
        assertEquals(-1, silentDown.vote)
        assertEquals(2, silentDown.upvotes)
        assertEquals(1, silentDown.downvotes)
        assertEquals(1, silentDown.netScore)

        // Downvoted (2 up, 1 down) -> Remove downvote (-1) => neutral (0), displayed 2, net returns to 2
        val removeDown = applySilentSquadVote(upvotes = 2, downvotes = 1, currentVote = -1, direction = -1)
        assertEquals(0, removeDown.vote)
        assertEquals(2, removeDown.upvotes)
        assertEquals(0, removeDown.downvotes)
        assertEquals(2, removeDown.netScore)

        // Downvoted (2 up, 1 down) -> Upvote (+1) in 1 tap => orange (+1), displayed 3, net 3
        val switchUp = applySilentSquadVote(upvotes = 2, downvotes = 1, currentVote = -1, direction = 1)
        assertEquals(1, switchUp.vote)
        assertEquals(3, switchUp.upvotes)
        assertEquals(0, switchUp.downvotes)
        assertEquals(3, switchUp.netScore)

        // Check toggle helper directly
        assertEquals(0, nextSquadVote(1, 1))
        assertEquals(0, nextSquadVote(-1, -1))
        assertEquals(-1, nextSquadVote(1, -1))
        assertEquals(1, nextSquadVote(-1, 1))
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
