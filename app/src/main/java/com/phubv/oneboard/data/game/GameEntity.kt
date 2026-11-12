package com.phubv.oneboard.data.game

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Table `game` (api.md §5). `result` null means unfinished; enums are stored by name. */
@Entity(tableName = "game", indices = [Index("result")])
data class GameEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startFen: String,
    /** Space-separated UCI moves; empty string for a game with no move yet. */
    val movesUci: String,
    val userColor: String,
    val level: Int,
    val result: String?,
    val endReason: String?,
    val createdAt: Long,
    val updatedAt: Long,
)
