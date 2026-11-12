package com.phubv.oneboard.domain.usecase.game

import com.phubv.oneboard.domain.model.Piece
import com.phubv.oneboard.domain.model.PieceColor
import com.phubv.oneboard.domain.model.PieceColor.BLACK
import com.phubv.oneboard.domain.model.PieceColor.WHITE
import com.phubv.oneboard.domain.model.PieceType
import com.phubv.oneboard.domain.model.PieceType.BISHOP
import com.phubv.oneboard.domain.model.PieceType.KNIGHT
import com.phubv.oneboard.domain.model.PieceType.PAWN
import com.phubv.oneboard.domain.model.PieceType.QUEEN
import com.phubv.oneboard.domain.model.PieceType.ROOK
import org.junit.Assert.assertEquals
import org.junit.Test

// AC-09: captured pieces are listed for each side.
class CapturedPiecesTest {

    /** A board with the standard material of both sides; squares do not matter for counting. */
    private fun fullMaterial(): MutableList<Piece?> {
        val list = mutableListOf<Piece?>()
        for (color in PieceColor.entries) {
            repeat(8) { list += Piece(color, PAWN) }
            repeat(2) { list += Piece(color, KNIGHT) }
            repeat(2) { list += Piece(color, BISHOP) }
            repeat(2) { list += Piece(color, ROOK) }
            list += Piece(color, QUEEN)
            list += Piece(color, PieceType.KING)
        }
        return list
    }

    private fun MutableList<Piece?>.remove(color: PieceColor, type: PieceType, times: Int = 1) {
        repeat(times) {
            val i = indexOfFirst { it == Piece(color, type) }
            removeAt(i)
        }
    }

    @Test
    fun startPositionHasNoCaptures() {
        val c = capturedPieces(fullMaterial())
        assertEquals(emptyList<PieceType>(), c.byWhite)
        assertEquals(emptyList<PieceType>(), c.byBlack)
    }

    @Test
    fun missingBlackPiecesAreCapturedByWhite() {
        val board = fullMaterial()
        board.remove(BLACK, PAWN, 2)
        board.remove(BLACK, KNIGHT)
        board.remove(WHITE, QUEEN)
        val c = capturedPieces(board)
        assertEquals(listOf(KNIGHT, PAWN, PAWN), c.byWhite)
        assertEquals(listOf(QUEEN), c.byBlack)
    }

    @Test
    fun listsAreOrderedByValue() {
        val board = fullMaterial()
        board.remove(BLACK, PAWN)
        board.remove(BLACK, ROOK)
        board.remove(BLACK, BISHOP)
        board.remove(BLACK, QUEEN)
        assertEquals(listOf(QUEEN, ROOK, BISHOP, PAWN), capturedPieces(board).byWhite)
    }

    @Test
    fun promotionDoesNotCountAsACapturedPawn() {
        // White promoted a pawn to a second queen and lost nothing.
        val board = fullMaterial()
        board.remove(WHITE, PAWN)
        board += Piece(WHITE, QUEEN)
        val c = capturedPieces(board)
        assertEquals(emptyList<PieceType>(), c.byWhite)
        assertEquals(emptyList<PieceType>(), c.byBlack)
    }

    @Test
    fun takenPromotedPieceShowsAsAPawn() {
        // White promoted a pawn, Black then took the new queen: one pawn's worth is gone.
        val board = fullMaterial()
        board.remove(WHITE, PAWN)
        assertEquals(listOf(PAWN), capturedPieces(board).byBlack)
    }
}
