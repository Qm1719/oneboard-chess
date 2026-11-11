package com.phubv.oneboard.domain.model

data class LegalMove(
    val uci: UciMove,
    val san: String,
    val isCapture: Boolean,
    val isCastle: Boolean,
    val promotion: PieceType?,
)
