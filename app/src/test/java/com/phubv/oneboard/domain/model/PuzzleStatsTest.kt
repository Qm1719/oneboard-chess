package com.phubv.oneboard.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

// AC-19: first-try accuracy in percent.
class PuzzleStatsTest {
    private fun stats(attempts: Int, firstTry: Int) = PuzzleStats(0, attempts, firstTry, 1200, 0, 0)

    @Test
    fun noAttemptsMeansZeroPercent() = assertEquals(0, stats(0, 0).firstTryAccuracyPercent)

    @Test
    fun roundsToTheNearestWholePercent() {
        assertEquals(33, stats(3, 1).firstTryAccuracyPercent)
        assertEquals(67, stats(3, 2).firstTryAccuracyPercent)
        assertEquals(100, stats(7, 7).firstTryAccuracyPercent)
        assertEquals(50, stats(2, 1).firstTryAccuracyPercent)
    }

    @Test
    fun newProfileStartsAt1200() = assertEquals(1200, PuzzleProfile.NEW.rating)

    @Test
    fun onlyAbandonedIsUnsolved() {
        assertEquals(
            listOf(true, true, true, false),
            AttemptOutcome.entries.map { it.isSolved },
        )
    }
}
