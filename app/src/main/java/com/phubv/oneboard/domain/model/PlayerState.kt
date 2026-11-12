package com.phubv.oneboard.domain.model

enum class RepeatMode { OFF, ALL, ONE }

/**
 * What the UI knows about playback (OneScreen api.md §1.5, plus [isLive] for T20).
 *
 * @property track the current item, or null when nothing is loaded (the mini player is hidden).
 * @property durationMs 0 when unknown.
 */
data class PlayerState(
    val track: Track? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.OFF,
    val queueIndex: Int = 0,
    val queueSize: Int = 0,
    val isLive: Boolean = false,
    /** Waiting for data: a station that has not started yet, or one that stalled (T20). */
    val isBuffering: Boolean = false,
) {
    val hasTrack: Boolean get() = track != null
}

/** One-off things the player wants the screen to tell the user. */
sealed interface PlaybackEvent {
    /** The file could not be played; the player skipped to the next track (UC-03 A1). */
    data class TrackUnreadable(val title: String) : PlaybackEvent

    /**
     * A radio station did not start within 10 s, stalled for 10 s or dropped; playback was stopped
     * and the list stays (AC-39, NFR-N1).
     */
    data class StreamUnavailable(val title: String) : PlaybackEvent
}
