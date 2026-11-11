package com.phubv.oneboard.domain.model

/** What Kotlin holds of a game: the start position and the moves played. No board model. */
data class GameRecord(val startFen: String, val moves: List<UciMove>) {
    companion object {
        const val START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
    }
}
