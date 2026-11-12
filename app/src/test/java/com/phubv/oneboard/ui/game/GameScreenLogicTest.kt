package com.phubv.oneboard.ui.game

import com.phubv.oneboard.domain.model.GameResult
import com.phubv.oneboard.domain.model.GameRecord
import com.phubv.oneboard.domain.model.UserColor
import org.junit.Assert.assertEquals
import org.junit.Test

class GameScreenLogicTest {

    // AC-09: SAN with move numbers, "1. e4 e5 2. Nf3".
    @Test
    fun movesAreGroupedWithNumbers() {
        val rows = moveRows(GameRecord.START_FEN, listOf("e4", "e5", "Nf3"))
        assertEquals(listOf(MoveRow(1, "e4", "e5"), MoveRow(2, "Nf3", null)), rows)
    }

    @Test
    fun emptyHistoryHasNoRows() {
        assertEquals(emptyList<MoveRow>(), moveRows(GameRecord.START_FEN, emptyList()))
    }

    @Test
    fun gameStartingWithBlackStartsWithAHalfRow() {
        val fen = "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 7"
        val rows = moveRows(fen, listOf("e5", "Nf3", "Nc6"))
        assertEquals(listOf(MoveRow(7, null, "e5"), MoveRow(8, "Nf3", "Nc6")), rows)
    }

    // AC-05: the dialog names the result from the user's side.
    @Test
    fun outcomeIsReadAgainstTheUsersColour() {
        assertEquals(Outcome.Win, GameResult.WHITE_WINS.outcomeFor(UserColor.WHITE))
        assertEquals(Outcome.Loss, GameResult.WHITE_WINS.outcomeFor(UserColor.BLACK))
        assertEquals(Outcome.Win, GameResult.BLACK_WINS.outcomeFor(UserColor.BLACK))
        assertEquals(Outcome.Loss, GameResult.BLACK_WINS.outcomeFor(UserColor.WHITE))
        assertEquals(Outcome.Draw, GameResult.DRAW.outcomeFor(UserColor.WHITE))
    }
}
