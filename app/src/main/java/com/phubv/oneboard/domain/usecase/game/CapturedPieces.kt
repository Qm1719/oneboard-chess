package com.phubv.oneboard.domain.usecase.game

import com.phubv.oneboard.domain.model.Piece
import com.phubv.oneboard.domain.model.PieceColor
import com.phubv.oneboard.domain.model.PieceType

/**
 * Pieces taken so far, for the player rows of S03 (AC-09). Each list is ordered from the most to
 * the least valuable piece.
 *
 * @property byWhite black pieces White has taken.
 * @property byBlack white pieces Black has taken.
 */
data class CapturedPieces(val byWhite: List<PieceType>, val byBlack: List<PieceType>)

private val StartCount = mapOf(
    PieceType.QUEEN to 1,
    PieceType.ROOK to 2,
    PieceType.BISHOP to 2,
    PieceType.KNIGHT to 2,
    PieceType.PAWN to 8,
)

/**
 * Material still missing from the standard start, per colour. This is counting, not a chess rule.
 *
 * The board alone cannot tell a promoted piece from an original one, so a promotion is treated as
 * the pawn that became it: every piece above its starting count cancels one missing pawn. If a
 * promoted piece is later taken, it therefore shows as a pawn.
 */
fun capturedPieces(board: List<Piece?>): CapturedPieces = CapturedPieces(
    byWhite = missing(board, PieceColor.BLACK),
    byBlack = missing(board, PieceColor.WHITE),
)

private fun missing(board: List<Piece?>, color: PieceColor): List<PieceType> {
    val present = board.filterNotNull().filter { it.color == color }.groupingBy { it.type }.eachCount()
    fun count(type: PieceType) = present[type] ?: 0
    val promoted = StartCount.keys.filter { it != PieceType.PAWN }
        .sumOf { maxOf(0, count(it) - StartCount.getValue(it)) }
    return StartCount.keys.flatMap { type ->
        val gone = if (type == PieceType.PAWN) {
            StartCount.getValue(type) - count(type) - promoted
        } else {
            StartCount.getValue(type) - count(type)
        }
        List(maxOf(0, gone)) { type }
    }
}
