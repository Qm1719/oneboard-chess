package com.phubv.oneboard.data.library

import android.content.Context
import com.phubv.oneboard.data.db.AppDatabase
import com.phubv.oneboard.domain.repo.LibraryRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object LibraryModule {
    @Provides
    fun provideTrackDao(db: AppDatabase): TrackDao = db.trackDao()

    @Provides
    @Singleton
    fun provideDeviceAudioSource(@ApplicationContext context: Context): DeviceAudioSource =
        MediaStoreAudioSource(context)

    /** T18: replace [NoBundledTracks] with the reader of `assets/music/tracks.json`. */
    @Provides
    @Singleton
    fun provideBundledTrackSource(): BundledTrackSource = NoBundledTracks

    @Provides
    @Singleton
    fun provideLibraryRepository(
        dao: TrackDao,
        source: DeviceAudioSource,
        bundled: BundledTrackSource,
    ): LibraryRepository = RoomLibraryRepository(dao, source, bundled)
}
