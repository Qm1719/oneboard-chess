package com.phubv.oneboard.domain.model

enum class UserColor { WHITE, BLACK }

enum class GameResult { WHITE_WINS, BLACK_WINS, DRAW, ABANDONED }

enum class EndReason { CHECKMATE, STALEMATE, REPETITION, FIFTY_MOVE, INSUFFICIENT_MATERIAL, RESIGNATION, ABANDONED }

/** `result` null means the game is unfinished. */
data class Game(
    val id: Long,
    val record: GameRecord,
    val userColor: UserColor,
    val level: Int,
    val result: GameResult?,
    val endReason: EndReason?,
    val createdAt: Long,
    val updatedAt: Long,
)
