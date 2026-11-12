package com.phubv.oneboard.domain.puzzle

import org.junit.Assert.assertEquals
import org.junit.Test

// AC-16
class PuzzleRatingTest {

    private data class Case(
        val user: Int,
        val puzzle: Int,
        val win: Boolean,
        val ratedAttempts: Int,
        val expectedRating: Int,
    )

    @Test
    fun table() {
        val cases = listOf(
            // equal ratings: +16 / -16 with K = 32
            Case(1200, 1200, win = true, ratedAttempts = 0, expectedRating = 1216),
            Case(1200, 1200, win = false, ratedAttempts = 0, expectedRating = 1184),
            // a hard puzzle: win 29.09 -> 29, loss -2.91 -> -3
            Case(1200, 1600, win = true, ratedAttempts = 0, expectedRating = 1229),
            Case(1200, 1600, win = false, ratedAttempts = 0, expectedRating = 1197),
            // an easy puzzle: win 2.91 -> 3, loss -29.09 -> -29
            Case(1600, 1200, win = true, ratedAttempts = 0, expectedRating = 1603),
            Case(1600, 1200, win = false, ratedAttempts = 0, expectedRating = 1571),
            // K = 16 after 20 rated attempts: win 4.75 -> 5, loss -11.25 -> -11
            Case(1500, 1350, win = true, ratedAttempts = 25, expectedRating = 1505),
            Case(1500, 1350, win = false, ratedAttempts = 25, expectedRating = 1489),
            // clamp: 400..3000
            Case(400, 400, win = false, ratedAttempts = 0, expectedRating = 400),
            Case(400, 2000, win = false, ratedAttempts = 0, expectedRating = 400),
            Case(3000, 3000, win = true, ratedAttempts = 0, expectedRating = 3000),
            Case(2990, 3000, win = true, ratedAttempts = 0, expectedRating = 3000),
        )
        for (c in cases) {
            assertEquals(
                "user ${c.user} puzzle ${c.puzzle} win ${c.win} after ${c.ratedAttempts} attempts",
                c.expectedRating,
                PuzzleRating.update(c.user, c.puzzle, c.win, c.ratedAttempts),
            )
        }
    }

    @Test
    fun kFactorSwitchesAfterTwentyRatedAttempts() {
        assertEquals(32, PuzzleRating.kFactor(0))
        assertEquals(32, PuzzleRating.kFactor(19))
        assertEquals(16, PuzzleRating.kFactor(20))
        assertEquals(16, PuzzleRating.kFactor(500))
        // equal ratings and a win: +16 with K = 32 (19 attempts made), +8 with K = 16 (20 made)
        assertEquals(1216, PuzzleRating.update(1200, 1200, win = true, ratedAttempts = 19))
        assertEquals(1208, PuzzleRating.update(1200, 1200, win = true, ratedAttempts = 20))
    }

    @Test
    fun expectedScoreFollowsTheElo400Scale() {
        assertEquals(0.5, PuzzleRating.expected(1200, 1200), 1e-9)
        assertEquals(1.0 / 11.0, PuzzleRating.expected(1200, 1600), 1e-9)
        assertEquals(10.0 / 11.0, PuzzleRating.expected(1600, 1200), 1e-9)
    }
}
