package com.phubv.oneboard.data.di

import android.content.Context
import androidx.room.Room
import com.phubv.oneboard.data.db.AppDatabase
import com.phubv.oneboard.data.game.GameDao
import com.phubv.oneboard.data.game.RoomGameRepository
import com.phubv.oneboard.domain.repo.GameRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    // No destructive migration: games must survive schema changes (api.md §5).
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME).build()

    @Provides
    fun provideGameDao(db: AppDatabase): GameDao = db.gameDao()

    @Provides
    @Singleton
    fun provideGameRepository(dao: GameDao): GameRepository = RoomGameRepository(dao)
}
