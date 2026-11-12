package com.phubv.oneboard.data.di

import android.content.Context
import com.phubv.oneboard.BuildConfig
import com.phubv.oneboard.R
import com.phubv.oneboard.data.online.CreditFormatter
import com.phubv.oneboard.data.online.JamendoApi
import com.phubv.oneboard.data.online.JamendoClientId
import com.phubv.oneboard.data.online.RadioBrowserApi
import com.phubv.oneboard.data.online.UserAgentInterceptor
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton

/**
 * Retrofit and OkHttp for online songs and radio (T20). Every call has a 10 s limit (NFR-N1). There
 * is no logging interceptor: a Jamendo URL and body carry the `client_id` (AC-30), and there is no
 * disk cache for audio (ExoPlayer is built without one).
 */
@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    private const val TIMEOUT_SECONDS = 10L
    private const val JAMENDO_BASE_URL = "https://api.jamendo.com/v3.0/"

    /** Required by Retrofit; every Radio Browser call passes its own full URL (mirrors). */
    private const val RADIO_BASE_URL = "https://de1.api.radio-browser.info/"
    private const val RADIO = "radio"

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .callTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    @Provides
    @Singleton
    @Named(RADIO)
    fun provideRadioClient(base: OkHttpClient): OkHttpClient = base.newBuilder()
        .addInterceptor(UserAgentInterceptor("OneBoardChess/${BuildConfig.VERSION_NAME}"))
        .build()

    @Provides
    @Singleton
    fun provideJamendoApi(client: OkHttpClient, json: Json): JamendoApi =
        retrofit(JAMENDO_BASE_URL, client, json).create(JamendoApi::class.java)

    @Provides
    @Singleton
    fun provideRadioBrowserApi(@Named(RADIO) client: OkHttpClient, json: Json): RadioBrowserApi =
        retrofit(RADIO_BASE_URL, client, json).create(RadioBrowserApi::class.java)

    @Provides
    @JamendoClientId
    fun provideJamendoClientId(): String = BuildConfig.JAMENDO_CLIENT_ID

    @Provides
    @Singleton
    fun provideCreditFormatter(@ApplicationContext context: Context): CreditFormatter =
        CreditFormatter { artist -> context.getString(R.string.player_jamendo_credit, artist) }

    private fun retrofit(baseUrl: String, client: OkHttpClient, json: Json): Retrofit = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
}
