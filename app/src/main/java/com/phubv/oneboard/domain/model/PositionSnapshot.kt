package com.phubv.oneboard.domain.model

/** Everything the UI needs about one position, as reported by the engine. */
data class PositionSnapshot(
    val fen: String,
    val whiteToMove: Boolean,
    /** 64 squares, a1..h8. */
    val board: List<Piece?>,
    val inCheck: Boolean,
    val status: GameStatus,
    val legalMoves: List<LegalMove>,
    val sanHistory: List<String>,
    val lastMove: UciMove?,
    val halfmoveClock: Int,
)
