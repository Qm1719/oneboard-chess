package com.phubv.oneboard.data.player

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.phubv.oneboard.domain.model.Track
import com.phubv.oneboard.domain.model.TrackOrigin

private const val EXTRA_ORIGIN = "origin"
private const val EXTRA_CREDIT = "credit"
private const val EXTRA_LICENSE = "license"
private const val EXTRA_PAGE = "page"

/** Media id = track id; the origin and the online credit fields travel in the metadata extras. */
internal fun Track.toMediaItem(): MediaItem {
    val extras = Bundle().apply {
        putString(EXTRA_ORIGIN, origin.name)
        creditLine?.let { putString(EXTRA_CREDIT, it) }
        licenseUrl?.let { putString(EXTRA_LICENSE, it) }
        pageUrl?.let { putString(EXTRA_PAGE, it) }
    }
    return MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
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
        durationMs = meta.durationMs ?: 0,
        origin = extras?.getString(EXTRA_ORIGIN)?.let { name -> TrackOrigin.entries.firstOrNull { it.name == name } }
            ?: TrackOrigin.DEVICE,
        creditLine = extras?.getString(EXTRA_CREDIT),
        licenseUrl = extras?.getString(EXTRA_LICENSE),
        pageUrl = extras?.getString(EXTRA_PAGE),
    )
}
