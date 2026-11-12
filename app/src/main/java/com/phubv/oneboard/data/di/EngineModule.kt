package com.phubv.oneboard.data.di

import com.phubv.oneboard.data.engine.NativeChessEngine
import com.phubv.oneboard.domain.repo.ChessEngine
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class EngineModule {
    @Binds
    @Singleton
    abstract fun bindChessEngine(impl: NativeChessEngine): ChessEngine
}
