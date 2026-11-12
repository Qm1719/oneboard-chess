package com.phubv.oneboard.ui.home

import com.phubv.oneboard.domain.model.Game
import com.phubv.oneboard.domain.model.GameRecord
import com.phubv.oneboard.domain.model.UciMove
import com.phubv.oneboard.domain.model.UserColor
import org.junit.Assert.assertEquals
import org.junit.Test

// AC-01: the Resume card names the level and the move the game is at.
class HomeUiStateTest {
    private fun gameWithHalfMoves(count: Int) = Game(
        id = 1,
        record = GameRecord(
            GameRecord.START_FEN,
            List(count) { UciMove(if (it % 2 == 0) "e2e4" else "e7e5") },
        ),
        userColor = UserColor.WHITE,
        level = 5,
        result = null,
        endReason = null,
        createdAt = 0,
        updatedAt = 0,
    )

    @Test
    fun newGameIsMoveOne() = assertEquals(1, gameWithHalfMoves(0).currentMoveNumber())

    @Test
    fun afterOneHalfMoveBlackIsStillOnMoveOne() = assertEquals(1, gameWithHalfMoves(1).currentMoveNumber())

    @Test
    fun afterTwentySixHalfMovesItIsMoveFourteen() = assertEquals(14, gameWithHalfMoves(26).currentMoveNumber())

    @Test
    fun afterTwentySevenHalfMovesItIsStillMoveFourteen() = assertEquals(14, gameWithHalfMoves(27).currentMoveNumber())
}
