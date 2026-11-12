package com.phubv.oneboard.data.player

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.phubv.oneboard.domain.model.Track
import com.phubv.oneboard.domain.model.TrackOrigin

private const val EXTRA_ORIGIN = "origin"
private const val EXTRA_CREDIT = "credit"
private const val EXTRA_LICENSE = "license"
private const val EXTRA_PAGE = "page"
private const val EXTRA_COUNTRY = "country"
private const val EXTRA_CODEC = "codec"
private const val EXTRA_BITRATE = "bitrate"

/** Media id = track id; the origin and the online credit fields travel in the metadata extras. */
internal fun Track.toMediaItem(): MediaItem {
    val extras = Bundle().apply {
        putString(EXTRA_ORIGIN, origin.name)
        creditLine?.let { putString(EXTRA_CREDIT, it) }
        licenseUrl?.let { putString(EXTRA_LICENSE, it) }
        pageUrl?.let { putString(EXTRA_PAGE, it) }
        countryCode?.let { putString(EXTRA_COUNTRY, it) }
        codec?.let { putString(EXTRA_CODEC, it) }
        if (bitrateKbps > 0) putInt(EXTRA_BITRATE, bitrateKbps)
    }
    return MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setArtworkUri(artworkUrl?.let(Uri::parse))
                .setDurationMs(durationMs.takeIf { it > 0 })
                .setExtras(extras)
                .build(),
        )
        .build()
}

/** Inverse of [toMediaItem]; used for the item the session reports. */
internal fun MediaItem.toTrack(): Track {
    val meta = mediaMetadata
    val extras = meta.extras
    return Track(
        id = mediaId.toLongOrNull() ?: 0,
        uri = localConfiguration?.uri?.toString().orEmpty(),
        title = meta.title?.toString().orEmpty(),
        artist = meta.artist?.toString(),
        album = meta.albumTitle?.toString(),
        artworkUrl = meta.artworkUri?.toString(),
        durationMs = meta.durationMs ?: 0,
        origin = extras?.getString(EXTRA_ORIGIN)?.let { name -> TrackOrigin.entries.firstOrNull { it.name == name } }
            ?: TrackOrigin.DEVICE,
        creditLine = extras?.getString(EXTRA_CREDIT),
        licenseUrl = extras?.getString(EXTRA_LICENSE),
        pageUrl = extras?.getString(EXTRA_PAGE),
        countryCode = extras?.getString(EXTRA_COUNTRY),
        codec = extras?.getString(EXTRA_CODEC),
        bitrateKbps = extras?.getInt(EXTRA_BITRATE) ?: 0,
    )
}

/** A radio station: a live item with no duration and no seek (AC-39). */
internal fun MediaItem.isRadio(): Boolean =
    mediaMetadata.extras?.getString(EXTRA_ORIGIN) == TrackOrigin.RADIO.name
