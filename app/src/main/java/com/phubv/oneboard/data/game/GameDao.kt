package com.phubv.oneboard.data.game

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
abstract class GameDao {
    @Query("SELECT * FROM game WHERE result IS NULL ORDER BY id DESC LIMIT 1")
    abstract fun observeUnfinished(): Flow<GameEntity?>

    @Query("SELECT * FROM game WHERE result IS NULL ORDER BY id DESC LIMIT 1")
    abstract suspend fun getUnfinished(): GameEntity?

    @Insert
    abstract suspend fun insert(game: GameEntity): Long

    /** Sets every unfinished game to ABANDONED; returns how many rows changed. */
    @Query(
        "UPDATE game SET result = 'ABANDONED', endReason = 'ABANDONED', updatedAt = :now " +
            "WHERE result IS NULL",
    )
    abstract suspend fun abandonUnfinished(now: Long): Int

    /**
     * Overwrites the mutable columns of game [id]. An ABANDONED game is never touched, so a late
     * save cannot bring a replaced game back and leave two unfinished games. Returns rows changed.
     */
    @Query(
        "UPDATE game SET movesUci = :movesUci, userColor = :userColor, level = :level, " +
            "result = :result, endReason = :endReason, updatedAt = :updatedAt " +
            "WHERE id = :id AND (result IS NULL OR result <> 'ABANDONED')",
    )
    abstract suspend fun update(
        id: Long,
        movesUci: String,
        userColor: String,
        level: Int,
        result: String?,
        endReason: String?,
        updatedAt: Long,
    ): Int

    /** Starts a game: the old unfinished one becomes ABANDONED and the new row is inserted, atomically. */
    @Transaction
    open suspend fun replaceUnfinished(game: GameEntity, now: Long): Long {
        abandonUnfinished(now)
        return insert(game)
    }
}
