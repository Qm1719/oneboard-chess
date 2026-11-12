package com.phubv.oneboard.data.settings

import com.phubv.oneboard.data.db.AppDatabase
import com.phubv.oneboard.domain.repo.SettingsRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SettingsModule {
    @Provides
    fun provideSettingDao(db: AppDatabase): SettingDao = db.settingDao()

    @Provides
    @Singleton
    fun provideSettingsRepository(dao: SettingDao): SettingsRepository = RoomSettingsRepository(dao)
}
