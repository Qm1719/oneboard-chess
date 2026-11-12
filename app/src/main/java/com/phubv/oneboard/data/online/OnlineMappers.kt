package com.phubv.oneboard.data.online

import com.phubv.oneboard.domain.model.RadioStation
import com.phubv.oneboard.domain.model.Track
import com.phubv.oneboard.domain.model.TrackIds
import com.phubv.oneboard.domain.model.TrackOrigin

/** Builds the credit line "<artist> · Music from Jamendo" from the string resource (api.md §3.2). */
fun interface CreditFormatter {
    fun format(artist: String): String
}

/** Codecs ExoPlayer plays here (api.md §3.2b). HLS needs another Media3 module, so it is skipped separately. */
private val PlayableCodecs = setOf("MP3", "AAC", "AAC+", "OGG")

/** api.md §3.2: a result without `audio` or with a non-numeric id is skipped. */
internal fun JamendoTrackDto.toTrackOrNull(credit: CreditFormatter): Track? {
    val jamendoId = id.toLongOrNull() ?: return null
    val stream = audio?.takeIf { it.startsWith("https://", ignoreCase = true) } ?: return null
    val artist = artistName.trim().takeIf { it.isNotEmpty() }
    return Track(
        id = TrackIds.online(jamendoId),
        uri = stream,
        title = name.trim(),
        artist = artist,
        album = albumName?.trim()?.takeIf { it.isNotEmpty() },
        durationMs = duration.coerceAtLeast(0) * 1000L,
        origin = TrackOrigin.ONLINE,
        artworkUrl = image.httpsOrNull(),
        creditLine = credit.format(artist.orEmpty()),
        licenseUrl = licenseCcUrl?.takeIf { it.isNotBlank() },
        pageUrl = shareurl?.takeIf { it.isNotBlank() },
    )
}

/**
 * api.md §3.2b plus the T20 decisions (2026-11-12): keep a station only if its last check passed,
 * its resolved URL is https (cleartext is off), it is not HLS, and its codec is MP3, AAC, AAC+ or OGG.
 */
internal fun StationDto.toStationOrNull(): RadioStation? {
    if (lastcheckok != 1 || hls == 1) return null
    val stream = urlResolved?.trim().orEmpty()
    if (!stream.startsWith("https://", ignoreCase = true)) return null
    val codecName = codec.trim().uppercase()
    if (codecName !in PlayableCodecs) return null
    val uuid = stationuuid.trim()
    val title = name.trim()
    if (uuid.isEmpty() || title.isEmpty()) return null
    return RadioStation(
        uuid = uuid,
        name = title,
        streamUrl = stream,
        iconUrl = favicon.httpsOrNull(),
        countryCode = countrycode?.trim()?.takeIf { it.isNotEmpty() },
        codec = codecName,
        bitrateKbps = bitrate.coerceAtLeast(0),
        tags = tags.split(',').map { it.trim() }.filter { it.isNotEmpty() },
    )
}

/** Images load over https only. */
private fun String?.httpsOrNull(): String? = this?.trim()?.takeIf { it.startsWith("https://", ignoreCase = true) }
