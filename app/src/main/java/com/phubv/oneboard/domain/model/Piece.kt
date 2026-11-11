package com.phubv.oneboard.domain.model

enum class PieceColor { WHITE, BLACK }

/** `letter` is the lower-case piece letter used in FEN and UCI promotions. */
enum class PieceType(val letter: Char) {
    PAWN('p'), KNIGHT('n'), BISHOP('b'), ROOK('r'), QUEEN('q'), KING('k');

    companion object {
        fun fromLetter(letter: Char): PieceType? = entries.firstOrNull { it.letter == letter.lowercaseChar() }
    }
}

data class Piece(val color: PieceColor, val type: PieceType)
