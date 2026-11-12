package com.phubv.oneboard.domain.puzzle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// AC-13, AC-14 (the six cases of test-strategy.md §3 are really in the fixture file)
class PuzzleFixtureTest {

    @Test
    fun sixPuzzlesInTheShippedFormat() {
        assertEquals(6, PuzzleFixtures.all.size)
        assertEquals(6, PuzzleFixtures.all.map { it.id }.toSet().size)
        for (p in PuzzleFixtures.all) {
            assertTrue("${p.id}: even number of moves, at least 2", p.moves.size >= 2 && p.moves.size % 2 == 0)
            assertEquals("${p.id}: six FEN fields", 6, p.fen.split(' ').size)
        }
    }

    @Test
    fun theLinesCoverTheSixCases() {
        fun moves(id: String) = PuzzleFixtures.get(id).moves.map { it.value }

        assertEquals(2, moves(PuzzleFixtures.ONE_MOVE).size) // one user move
        assertEquals(6, moves(PuzzleFixtures.MULTI_MOVE).size) // three user moves
        assertTrue("mate in one", "mateIn1" in PuzzleFixtures.get(PuzzleFixtures.TWO_MATES).themes)
        assertTrue("queen promotion", moves(PuzzleFixtures.PROMOTION).last().endsWith("q"))
        assertTrue("under-promotion", moves(PuzzleFixtures.UNDER_PROMOTION).last().endsWith("n"))
        assertTrue(
            "castling written as the king's two-square move (api.md §2.2)",
            moves(PuzzleFixtures.CASTLING).containsAll(listOf("e8c8", "e1g1")),
        )
    }
}
