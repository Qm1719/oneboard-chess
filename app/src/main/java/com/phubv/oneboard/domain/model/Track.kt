package com.phubv.oneboard.domain.model

/** Where a track comes from (api.md §4). All origins play through the same player. */
enum class TrackOrigin { BUNDLED, DEVICE, ONLINE, RADIO }

/**
 * One playable item. [id] is the MediaStore id for [TrackOrigin.DEVICE] and negative for
 * [TrackOrigin.BUNDLED]. [artist] null means unknown; the UI shows `unknown_artist`.
 * The last three fields are for online songs (T20).
 */
data class Track(
    val id: Long,
    val uri: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val durationMs: Long,
    val origin: TrackOrigin,
    val artworkUrl: String? = null,
    val creditLine: String? = null,
    val licenseUrl: String? = null,
    val pageUrl: String? = null,
)
