package com.phubv.oneboard.data.online

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * Wire formats, checked against live responses on 2026-11-12 (api.md §3.2, §3.2b). Unknown keys are
 * ignored. Never log a body: Jamendo's `headers.next` repeats the client_id in a URL.
 */

@Serializable
data class JamendoResponse(
    val headers: JamendoHeaders = JamendoHeaders(),
    val results: List<JamendoTrackDto> = emptyList(),
)

/** `status` is "success" or "failed"; a failure still comes with HTTP 200 (code 5 = invalid client_id). */
@Serializable
data class JamendoHeaders(
    val status: String = "",
    val code: Int = 0,
    @SerialName("error_message") val errorMessage: String = "",
)

@Serializable
data class JamendoTrackDto(
    /** A string in the live data, e.g. "1347774". */
    val id: String = "",
    val name: String = "",
    @SerialName("artist_name") val artistName: String = "",
    @SerialName("album_name") val albumName: String? = null,
    /** Seconds. */
    val duration: Int = 0,
    val audio: String? = null,
    val image: String? = null,
    val shareurl: String? = null,
    @SerialName("license_ccurl") val licenseCcUrl: String? = null,
)

@Serializable
data class StationDto(
    val stationuuid: String = "",
    val name: String = "",
    @SerialName("url_resolved") val urlResolved: String? = null,
    val favicon: String? = null,
    val tags: String = "",
    val countrycode: String? = null,
    val codec: String = "",
    val bitrate: Int = 0,
    val lastcheckok: Int = 0,
    val hls: Int = 0,
)
