package com.phubv.oneboard.ui.board

import com.phubv.oneboard.domain.model.PieceColor
import com.phubv.oneboard.domain.model.PieceType
import com.phubv.oneboard.domain.model.PositionSnapshot
import com.phubv.oneboard.domain.model.Square

/*
 * Pure drawing helpers. Nothing here knows a chess rule: they map squares to screen cells and read
 * the snapshot the engine produced (architecture.md §2 rule 5).
 */

/** A cell of the 8 × 8 grid as drawn: column 0 and row 0 are the top-left corner. */
internal data class GridPos(val col: Int, val row: Int)

/** Where [square] is drawn when the [bottom] colour's pieces are at the bottom of the screen. */
internal fun gridPos(square: Square, bottom: PieceColor): GridPos = when (bottom) {
    PieceColor.WHITE -> GridPos(col = square.file, row = 7 - square.rank)
    PieceColor.BLACK -> GridPos(col = 7 - square.file, row = square.rank)
}

/** Inverse of [gridPos]. */
internal fun squareAt(col: Int, row: Int, bottom: PieceColor): Square = when (bottom) {
    PieceColor.WHITE -> Square((7 - row) * 8 + col)
    PieceColor.BLACK -> Square(row * 8 + (7 - col))
}

/** a1 is a dark square. */
internal fun isLightSquare(square: Square): Boolean = (square.file + square.rank) % 2 == 1

/** The file letter is drawn on the bottom row and the rank number on the left column of the screen. */
internal fun fileLabel(square: Square, bottom: PieceColor): String? =
    if (gridPos(square, bottom).row == 7) "${'a' + square.file}" else null

internal fun rankLabel(square: Square, bottom: PieceColor): String? =
    if (gridPos(square, bottom).col == 0) "${square.rank + 1}" else null

/** The square of the king that is in check, read from the snapshot; null when nobody is in check. */
internal fun checkedKingSquare(snapshot: PositionSnapshot): Square? {
    if (!snapshot.inCheck) return null
    val side = if (snapshot.whiteToMove) PieceColor.WHITE else PieceColor.BLACK
    val index = snapshot.board.indexOfFirst { it?.type == PieceType.KING && it.color == side }
    return if (index >= 0) Square(index) else null
}

/** A move was just added to the end of the game: the one case where the board slides a piece. */
internal fun isOneMoveAhead(previousHistorySize: Int, snapshot: PositionSnapshot): Boolean =
    snapshot.lastMove != null && snapshot.sanHistory.size == previousHistorySize + 1

/** Piece order in the promotion picker (screens.md S04). */
internal val PromotionChoices: List<PieceType> =
    listOf(PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT)
