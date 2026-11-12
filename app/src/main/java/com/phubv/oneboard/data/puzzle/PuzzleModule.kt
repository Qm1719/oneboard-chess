package com.phubv.oneboard.data.puzzle

import android.content.Context
import com.phubv.oneboard.data.db.AppDatabase
import com.phubv.oneboard.domain.repo.PuzzleRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object PuzzleModule {
    @Provides
    fun providePuzzleDao(db: AppDatabase): PuzzleDao = db.puzzleDao()

    @Provides
    @Singleton
    fun providePuzzleSource(@ApplicationContext context: Context): PuzzleSource = AssetPuzzleSource(context)

    @Provides
    @Singleton
    fun providePuzzleRepository(dao: PuzzleDao, importer: PuzzleImporter): PuzzleRepository =
        RoomPuzzleRepository(dao, importer)
}
