package com.phubv.oneboard.data.db

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import com.phubv.oneboard.data.game.GameDao
import com.phubv.oneboard.data.game.GameEntity
import com.phubv.oneboard.data.puzzle.PuzzleAttemptEntity
import com.phubv.oneboard.data.puzzle.PuzzleDao
import com.phubv.oneboard.data.puzzle.PuzzleEntity
import com.phubv.oneboard.data.puzzle.PuzzleProfileEntity
import com.phubv.oneboard.data.puzzle.PuzzleThemeEntity

/** The single database `oneboard.db` (api.md §5). Later tasks add their tables and bump the version with a migration. */
@Database(
    entities = [
        GameEntity::class,
        PuzzleEntity::class,
        PuzzleThemeEntity::class,
        PuzzleAttemptEntity::class,
        PuzzleProfileEntity::class,
    ],
    version = 2,
    exportSchema = true,
    // 1 -> 2 (T14) only adds the four puzzle tables, so Room can generate the migration; games are kept.
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun gameDao(): GameDao
    abstract fun puzzleDao(): PuzzleDao

    companion object {
        const val NAME = "oneboard.db"
    }
}
