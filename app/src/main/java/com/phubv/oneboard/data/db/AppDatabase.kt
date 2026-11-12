package com.phubv.oneboard.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import com.phubv.oneboard.data.game.GameDao
import com.phubv.oneboard.data.game.GameEntity

/** The single database `oneboard.db` (api.md §5). Later tasks add their tables and bump the version with a migration. */
@Database(entities = [GameEntity::class], version = 1, exportSchema = true)
abstract class AppDatabase : RoomDatabase() {
    abstract fun gameDao(): GameDao

    companion object {
        const val NAME = "oneboard.db"
    }
}
