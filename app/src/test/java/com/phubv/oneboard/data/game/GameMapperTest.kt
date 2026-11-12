package com.phubv.oneboard.data.game

import com.phubv.oneboard.domain.model.EndReason
import com.phubv.oneboard.domain.model.Game
import com.phubv.oneboard.domain.model.GameRecord
import com.phubv.oneboard.domain.model.GameResult
import com.phubv.oneboard.domain.model.UciMove
import com.phubv.oneboard.domain.model.UserColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// AC-10: what is stored must read back as the same game.
class GameMapperTest {

    private val game = Game(
        id = 7,
        record = GameRecord(
            GameRecord.START_FEN,
            listOf("e2e4", "e7e5", "g1f3", "a7a8q").map(::UciMove),
        ),
        userColor = UserColor.BLACK,
        level = 5,
        result = null,
        endReason = null,
        createdAt = 10,
        updatedAt = 20,
    )

    @Test
    fun roundTrip_unfinishedGame() {
        assertEquals(game, game.toEntity().toGame())
    }

    @Test
    fun roundTrip_finishedGame() {
        val done = game.copy(result = GameResult.BLACK_WINS, endReason = EndReason.CHECKMATE)
        assertEquals(done, done.toEntity().toGame())
    }

    @Test
    fun movesAreStoredSpaceSeparated() {
        assertEquals("e2e4 e7e5 g1f3 a7a8q", game.toEntity().movesUci)
    }

    @Test
    fun emptyMoveList_roundTrips() {
        val fresh = game.copy(record = GameRecord(GameRecord.START_FEN, emptyList()))
        assertEquals("", fresh.toEntity().movesUci)
        assertEquals(fresh, fresh.toEntity().toGame())
    }

    @Test
    fun unreadableRows_returnNull() {
        val row = game.toEntity()
        assertNull(row.copy(userColor = "GREEN").toGame())
        assertNull(row.copy(result = "WON").toGame())
        assertNull(row.copy(endReason = "BORED").toGame())
        assertNull(row.copy(movesUci = "e2e4 zz99").toGame())
    }
}
