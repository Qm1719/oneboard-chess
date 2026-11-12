package com.phubv.oneboard.ui.board

import androidx.compose.ui.unit.dp
import com.phubv.oneboard.domain.model.GameStatus
import com.phubv.oneboard.domain.model.Piece
import com.phubv.oneboard.domain.model.PieceColor
import com.phubv.oneboard.domain.model.PieceType
import com.phubv.oneboard.domain.model.PositionSnapshot
import com.phubv.oneboard.domain.model.Square
import com.phubv.oneboard.domain.model.UciMove
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// AC-03 (board draws and reports the squares it is given), AC-04 (UI part), AC-31 (labels).
class BoardGeometryTest {
    private fun sq(name: String) = Square.fromName(name)!!

    private fun snapshot(
        board: List<Piece?> = List(64) { null },
        whiteToMove: Boolean = true,
        inCheck: Boolean = false,
        history: Int = 0,
        lastMove: String? = null,
    ) = PositionSnapshot(
        fen = "x",
        whiteToMove = whiteToMove,
        board = board,
        inCheck = inCheck,
        status = GameStatus.ONGOING,
        legalMoves = emptyList(),
        sanHistory = List(history) { "m" },
        lastMove = lastMove?.let(::UciMove),
        halfmoveClock = 0,
    )

    @Test
    fun whiteAtBottomPutsA1BottomLeftAndH8TopRight() {
        assertEquals(GridPos(col = 0, row = 7), gridPos(sq("a1"), PieceColor.WHITE))
        assertEquals(GridPos(col = 7, row = 0), gridPos(sq("h8"), PieceColor.WHITE))
    }

    @Test
    fun blackAtBottomPutsH8BottomLeftAndA1TopRight() {
        assertEquals(GridPos(col = 0, row = 7), gridPos(sq("h8"), PieceColor.BLACK))
        assertEquals(GridPos(col = 7, row = 0), gridPos(sq("a1"), PieceColor.BLACK))
    }

    @Test
    fun squareAtIsTheInverseOfGridPosForEverySquareAndBothOrientations() {
        for (bottom in PieceColor.entries) {
            for (index in 0..63) {
                val square = Square(index)
                val pos = gridPos(square, bottom)
                assertEquals(square, squareAt(pos.col, pos.row, bottom))
            }
        }
    }

    @Test
    fun a1IsDarkAndH1IsLight() {
        assertFalse(isLightSquare(sq("a1")))
        assertTrue(isLightSquare(sq("h1")))
        assertTrue(isLightSquare(sq("a2")))
    }

    @Test
    fun coordinatesSitOnTheBottomRowAndLeftColumnOfTheScreen() {
        assertEquals("a", fileLabel(sq("a1"), PieceColor.WHITE))
        assertEquals("1", rankLabel(sq("a1"), PieceColor.WHITE))
        assertNull(fileLabel(sq("a2"), PieceColor.WHITE))
        assertNull(rankLabel(sq("b1"), PieceColor.WHITE))
        // Turned board: the labels move with the edge.
        assertEquals("h", fileLabel(sq("h8"), PieceColor.BLACK))
        assertEquals("8", rankLabel(sq("h8"), PieceColor.BLACK))
        assertNull(fileLabel(sq("a1"), PieceColor.BLACK))
    }

    @Test
    fun checkedKingIsTheKingOfTheSideToMove() {
        val board = MutableList<Piece?>(64) { null }
        board[sq("e1").index] = Piece(PieceColor.WHITE, PieceType.KING)
        board[sq("e8").index] = Piece(PieceColor.BLACK, PieceType.KING)
        assertEquals(sq("e1"), checkedKingSquare(snapshot(board, whiteToMove = true, inCheck = true)))
        assertEquals(sq("e8"), checkedKingSquare(snapshot(board, whiteToMove = false, inCheck = true)))
        assertNull(checkedKingSquare(snapshot(board, inCheck = false)))
    }

    @Test
    fun slideHappensOnlyWhenExactlyOneMoveWasAdded() {
        assertTrue(isOneMoveAhead(3, snapshot(history = 4, lastMove = "e2e4")))
        assertFalse("undo", isOneMoveAhead(4, snapshot(history = 3, lastMove = "e2e4")))
        assertFalse("same position", isOneMoveAhead(4, snapshot(history = 4, lastMove = "e2e4")))
        assertFalse("resume jumps several moves", isOneMoveAhead(0, snapshot(history = 20, lastMove = "e2e4")))
        assertFalse("no last move", isOneMoveAhead(0, snapshot(history = 1, lastMove = null)))
    }

    @Test
    fun promotionChoicesAreQueenRookBishopKnight() {
        assertEquals(
            listOf(PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT),
            PromotionChoices,
        )
    }

    @Test
    fun everyPieceHasATextGlyphAndADescription() {
        for (type in PieceType.entries) {
            assertTrue(type.glyph().endsWith("︎"))
            assertEquals(2, type.glyph().length)
        }
        assertEquals(6, PieceType.entries.map { it.glyph() }.toSet().size)
    }

    @Test
    fun promotionCardOnTheTopEdgeGrowsDownward() {
        val (x, y) = promotionCardOffset(GridPos(col = 0, row = 0), boardSide = 320.dp, cardWidth = 56.dp, cardHeight = 224.dp)
        assertEquals(0.dp, x) // clamped inside the board
        assertEquals(0.dp, y)
    }

    @Test
    fun promotionCardOnTheBottomEdgeGrowsUpwardAndStaysInside() {
        val (x, y) = promotionCardOffset(GridPos(col = 7, row = 7), boardSide = 320.dp, cardWidth = 56.dp, cardHeight = 224.dp)
        assertEquals(264.dp, x) // 320 - 56
        assertEquals(96.dp, y) // 320 - 224
    }

    @Test
    fun promotionCardIsCentredOnAnInnerColumn() {
        val (x, _) = promotionCardOffset(GridPos(col = 3, row = 0), boardSide = 320.dp, cardWidth = 56.dp, cardHeight = 224.dp)
        assertEquals(40.dp * 3 + 20.dp - 28.dp, x)
    }
}
