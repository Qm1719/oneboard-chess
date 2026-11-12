package com.phubv.oneboard.domain.model

/** Where a track comes from (api.md §4). All origins play through the same player. */
enum class TrackOrigin { BUNDLED, DEVICE, ONLINE, RADIO }

/**
 * One playable item. [id] is the MediaStore id for [TrackOrigin.DEVICE] and negative for
 * [TrackOrigin.BUNDLED]; online songs and stations use the ranges of [TrackIds], so no two origins
 * share an id. [artist] null means unknown; the UI shows `unknown_artist`.
 * The credit, licence and page fields are for online songs, the last three for stations (T20).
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
    /** Radio only (T20): shown on Now Playing as "US · MP3 · 128 kbps". */
    val countryCode: String? = null,
    val codec: String? = null,
    val bitrateKbps: Int = 0,
)

/**
 * Id ranges of the four origins, so the player never mixes two items up: device ids are MediaStore
 * ids (below 2^31), bundled ids are negative, online songs start at 2^40, radio stations at 2^50.
 */
object TrackIds {
    private const val ONLINE_BASE = 1L shl 40
    private const val RADIO_BASE = 1L shl 50
    private const val RADIO_MASK = RADIO_BASE - 1

    /** Id of a Jamendo track. */
    fun online(jamendoId: Long): Long = ONLINE_BASE + jamendoId

    /** Id of a station: a 64-bit FNV-1a hash of its uuid, folded into the radio range (api.md §3.2b). */
    fun radio(stationUuid: String): Long {
        var hash = -0x340d631b7bdddcdbL // FNV offset basis
        for (ch in stationUuid) {
            hash = (hash xor ch.code.toLong()) * 0x100000001b3L
        }
        return RADIO_BASE or (hash and RADIO_MASK)
    }
}
