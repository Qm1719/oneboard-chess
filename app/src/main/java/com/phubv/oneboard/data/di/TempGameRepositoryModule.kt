package com.phubv.oneboard.data.di

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.Game
import com.phubv.oneboard.domain.model.GameRecord
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.UserColor
import com.phubv.oneboard.domain.repo.GameRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import javax.inject.Singleton

/**
 * TEMPORARY (T08). There is no stored-game implementation until T11, but Home needs a
 * [GameRepository] to build. This stub reports "no unfinished game" and stores nothing.
 * T11 deletes this file and binds the Room implementation in `DatabaseModule`.
 */
@Module
@InstallIn(SingletonComponent::class)
object TempGameRepositoryModule {
    @Provides
    @Singleton
    fun provideGameRepository(): GameRepository = NoStoredGames
}

private object NoStoredGames : GameRepository {
    override fun observeUnfinished(): Flow<Game?> = flowOf(null)

    override suspend fun getUnfinished(): Result<Game?, AppError> = Result.Ok(null)

    override suspend fun startNew(
        record: GameRecord,
        userColor: UserColor,
        level: Int,
    ): Result<Game, AppError> = Result.Err(AppError.Unknown)

    override suspend fun save(game: Game): Result<Unit, AppError> = Result.Err(AppError.Unknown)
}
