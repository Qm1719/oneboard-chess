package com.phubv.oneboard.data.db

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import com.phubv.oneboard.data.game.GameDao
import com.phubv.oneboard.data.game.GameEntity
import com.phubv.oneboard.data.library.TrackDao
import com.phubv.oneboard.data.library.TrackEntity
import com.phubv.oneboard.data.puzzle.PuzzleAttemptEntity
import com.phubv.oneboard.data.puzzle.PuzzleDao
import com.phubv.oneboard.data.puzzle.PuzzleEntity
import com.phubv.oneboard.data.puzzle.PuzzleProfileEntity
import com.phubv.oneboard.data.puzzle.PuzzleThemeEntity
import com.phubv.oneboard.data.settings.SettingDao
import com.phubv.oneboard.data.settings.SettingEntity

/** The single database `oneboard.db` (api.md §5). Later tasks add their tables and bump the version with a migration. */
@Database(
    entities = [
        GameEntity::class,
        PuzzleEntity::class,
        PuzzleThemeEntity::class,
        PuzzleAttemptEntity::class,
        PuzzleProfileEntity::class,
        TrackEntity::class,
        SettingEntity::class,
    ],
    version = 4,
    exportSchema = true,
    // 1 -> 2 (T14) adds the four puzzle tables, 2 -> 3 (T17) adds `track`, 3 -> 4 (T21) adds `setting`.
    // Each only adds tables, so Room generates the migrations and nothing stored is touched.
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
    ],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun gameDao(): GameDao
    abstract fun puzzleDao(): PuzzleDao
    abstract fun trackDao(): TrackDao
    abstract fun settingDao(): SettingDao

    companion object {
        const val NAME = "oneboard.db"
    }
}
