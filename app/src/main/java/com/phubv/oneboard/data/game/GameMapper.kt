package com.phubv.oneboard.data.game

import com.phubv.oneboard.domain.model.EndReason
import com.phubv.oneboard.domain.model.Game
import com.phubv.oneboard.domain.model.GameRecord
import com.phubv.oneboard.domain.model.GameResult
import com.phubv.oneboard.domain.model.UciMove
import com.phubv.oneboard.domain.model.UserColor

fun Game.toEntity(): GameEntity = GameEntity(
    id = id,
    startFen = record.startFen,
    movesUci = record.moves.joinToString(" ") { it.value },
    userColor = userColor.name,
    level = level,
    result = result?.name,
    endReason = endReason?.name,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

/** Null when the row cannot be read back (unknown enum name or a malformed move): treated as corrupt. */
fun GameEntity.toGame(): Game? {
    val color = UserColor.entries.firstOrNull { it.name == userColor } ?: return null
    val gameResult = if (result == null) null else GameResult.entries.firstOrNull { it.name == result } ?: return null
    val reason = if (endReason == null) null else EndReason.entries.firstOrNull { it.name == endReason } ?: return null
    val moves = movesUci.split(' ').filter { it.isNotEmpty() }.map { UciMove.parseOrNull(it) ?: return null }
    return Game(
        id = id,
        record = GameRecord(startFen, moves),
        userColor = color,
        level = level,
        result = gameResult,
        endReason = reason,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )
}
