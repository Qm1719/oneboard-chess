package com.phubv.oneboard.domain.model

/** One internet radio station from the Radio Browser (api.md §3.2b, §4). Only stations that passed the filter exist. */
data class RadioStation(
    val uuid: String,
    val name: String,
    val streamUrl: String,
    val iconUrl: String?,
    val countryCode: String?,
    val codec: String,
    val bitrateKbps: Int,
    val tags: List<String>,
)

/** The live item the player plays for a station: no artist, no duration (api.md §3.2b). */
fun RadioStation.toTrack(): Track = Track(
    id = TrackIds.radio(uuid),
    uri = streamUrl,
    title = name,
    artist = null,
    album = null,
    durationMs = 0,
    origin = TrackOrigin.RADIO,
    artworkUrl = iconUrl,
    countryCode = countryCode,
    codec = codec,
    bitrateKbps = bitrateKbps,
)
