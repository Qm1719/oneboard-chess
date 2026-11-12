package com.phubv.oneboard.data.online

import com.phubv.oneboard.domain.repo.OnlineMusicRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton

/** The Jamendo `client_id` from `BuildConfig`; blank when `local.properties` has none (AC-30). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class JamendoClientId

/** Binds the repository; the network objects it needs are in `data/di/NetworkModule`. */
@Module
@InstallIn(SingletonComponent::class)
object OnlineModule {
    @Provides
    @Singleton
    fun provideOnlineMusicRepository(
        jamendo: JamendoApi,
        radio: RadioBrowserApi,
        @JamendoClientId clientId: String,
        credit: CreditFormatter,
    ): OnlineMusicRepository = OnlineMusicRepositoryImpl(jamendo, radio, clientId, credit)
}
