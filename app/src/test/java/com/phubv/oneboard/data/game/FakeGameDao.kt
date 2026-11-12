package com.phubv.oneboard.data.game

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** In-memory [GameDao] that mirrors the SQL of the real one. */
class FakeGameDao : GameDao() {
    val rows = MutableStateFlow<List<GameEntity>>(emptyList())
    var failWith: Exception? = null
    private var nextId = 1L

    private fun check() {
        failWith?.let { throw it }
    }

    override fun observeUnfinished(): Flow<GameEntity?> =
        rows.map { list -> list.lastOrNull { it.result == null } }

    override suspend fun getUnfinished(): GameEntity? {
        check()
        return rows.value.lastOrNull { it.result == null }
    }

    override suspend fun insert(game: GameEntity): Long {
        check()
        val id = nextId++
        rows.value = rows.value + game.copy(id = id)
        return id
    }

    override suspend fun abandonUnfinished(now: Long): Int {
        check()
        var changed = 0
        rows.value = rows.value.map {
            if (it.result == null) {
                changed++
                it.copy(result = "ABANDONED", endReason = "ABANDONED", updatedAt = now)
            } else {
                it
            }
        }
        return changed
    }

    override suspend fun update(
        id: Long,
        movesUci: String,
        userColor: String,
        level: Int,
        result: String?,
        endReason: String?,
        updatedAt: Long,
    ): Int {
        check()
        var changed = 0
        rows.value = rows.value.map {
            if (it.id == id && it.result != "ABANDONED") {
                changed++
                it.copy(
                    movesUci = movesUci,
                    userColor = userColor,
                    level = level,
                    result = result,
                    endReason = endReason,
                    updatedAt = updatedAt,
                )
            } else {
                it
            }
        }
        return changed
    }
}
