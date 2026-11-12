package com.phubv.oneboard.data.online

import retrofit2.http.GET
import retrofit2.http.Query
import retrofit2.http.Url

/** `GET https://api.jamendo.com/v3.0/tracks/` (api.md §3.2). */
interface JamendoApi {
    @GET("tracks/?format=json")
    suspend fun tracks(
        @Query("client_id") clientId: String,
        @Query("search") search: String,
        @Query("limit") limit: Int,
        @Query("audioformat") audioFormat: String,
    ): JamendoResponse
}

/**
 * Radio Browser (api.md §3.2b). The host changes (mirrors), so every call gets its full URL in
 * [Url]; [RadioBrowserHosts] builds them.
 */
interface RadioBrowserApi {
    @GET
    suspend fun search(
        @Url url: String,
        @Query("name") name: String?,
        @Query("tag") tag: String?,
        @Query("hidebroken") hideBroken: Boolean,
        @Query("order") order: String,
        @Query("reverse") reverse: Boolean,
        @Query("limit") limit: Int,
    ): List<StationDto>

    /** Click report; the answer is ignored. */
    @GET
    suspend fun click(@Url url: String)
}

/** Mirrors in the order they are tried. `/json/servers` lists only these two (checked 2026-11-12). */
object RadioBrowserHosts {
    val default: List<String> = listOf("de1.api.radio-browser.info", "de2.api.radio-browser.info")

    fun searchUrl(host: String) = "https://$host/json/stations/search"

    fun clickUrl(host: String, stationUuid: String) = "https://$host/json/url/$stationUuid"
}
