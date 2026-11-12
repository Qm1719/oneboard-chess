package com.phubv.oneboard.data.library

import com.phubv.oneboard.domain.model.Track

/**
 * The tracks inside the APK (architecture.md §8.2). T18 replaces [NoBundledTracks] with an
 * implementation that reads `assets/music/tracks.json`, in `LibraryModule`.
 */
interface BundledTrackSource {
    fun tracks(): List<Track>
}

/** T17 placeholder: the Included tab shows its empty state until T18. */
object NoBundledTracks : BundledTrackSource {
    override fun tracks(): List<Track> = emptyList()
}
