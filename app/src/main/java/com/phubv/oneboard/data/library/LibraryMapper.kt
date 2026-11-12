package com.phubv.oneboard.data.library

import com.phubv.oneboard.domain.model.Track
import com.phubv.oneboard.domain.model.TrackOrigin

internal fun TrackEntity.toTrack() = Track(
    id = mediaStoreId,
    uri = uri,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    origin = TrackOrigin.DEVICE,
)
