package com.phubv.oneboard.data.di

import com.phubv.oneboard.data.sfx.SoundPoolSoundEffects
import com.phubv.oneboard.domain.repo.SoundEffects
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class AudioModule {
    @Binds
    abstract fun bindSoundEffects(impl: SoundPoolSoundEffects): SoundEffects
}
