package com.phubv.oneboard.data.player

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.phubv.oneboard.domain.model.PlaybackEvent
import com.phubv.oneboard.domain.model.PlayerState
import com.phubv.oneboard.domain.model.RepeatMode
import com.phubv.oneboard.domain.model.Track
import com.phubv.oneboard.domain.repo.PlaybackController
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [PlaybackController] over a Media3 `MediaController` bound to [PlaybackService]. Every call runs
 * on the main thread (the controller's application looper). Commands given before the connection
 * is ready wait and run once it is.
 */
@Singleton
class MediaControllerPlaybackController @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : PlaybackController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlayerState())
    private val _events = MutableSharedFlow<PlaybackEvent>(extraBufferCapacity = EVENT_BUFFER)
    private val pending = ArrayDeque<(MediaController) -> Unit>()

    private var controller: MediaController? = null
    private var connection: ListenableFuture<MediaController>? = null

    /** Unreadable tracks skipped in a row; when it reaches the queue size, playback stops (no endless loop). */
    private var consecutiveErrors = 0

    /** A station that does not start, or stalls, for [LIVE_TIMEOUT_MS] is stopped with a message (AC-39). */
    private val watchdog = LiveStreamWatchdog(scope, LIVE_TIMEOUT_MS) { stationFailed() }

    override val state: StateFlow<PlayerState> = _state.asStateFlow()
    override val events: Flow<PlaybackEvent> = _events.asSharedFlow()

    init {
        scope.launch {
            connect()
            // The position moves without any player event; the mini player and the seek bar read it from here.
            while (true) {
                delay(POSITION_TICK_MS)
                if (_state.value.isPlaying) publish()
            }
        }
    }

    override fun play(queue: List<Track>, startIndex: Int) = withController { c ->
        if (queue.isEmpty()) return@withController
        consecutiveErrors = 0
        c.setMediaItems(queue.map { it.toMediaItem() }, startIndex.coerceIn(queue.indices), 0L)
        c.prepare()
        c.play()
    }

    override fun pause() = withController { it.pause() }
    override fun resume() = withController { it.play() }
    override fun next() = withController { it.seekToNextMediaItem() }
    override fun previous() = withController { it.seekToPreviousMediaItem() }
    // A live station has no position to seek to (AC-39).
    override fun seekTo(positionMs: Long) = withController { if (!it.isLive()) it.seekTo(positionMs) }
    override fun setShuffle(enabled: Boolean) = withController { it.shuffleModeEnabled = enabled }

    override fun setRepeat(mode: RepeatMode) = withController {
        it.repeatMode = when (mode) {
            RepeatMode.OFF -> Player.REPEAT_MODE_OFF
            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
        }
    }

    private fun withController(action: (MediaController) -> Unit) {
        val ready = controller
        if (ready != null) {
            action(ready)
        } else {
            pending += action
            connect()
        }
    }

    private fun connect() {
        if (connection != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        connection = future
        future.addListener(
            {
                val connected = try {
                    future.get()
                } catch (e: Exception) {
                    // The service could not be reached: drop queued commands and allow a retry on the next call.
                    connection = null
                    pending.clear()
                    return@addListener
                }
                connected.addListener(listener)
                controller = connected
                publish()
                while (pending.isNotEmpty()) pending.removeFirst()(connected)
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.contains(Player.EVENT_IS_PLAYING_CHANGED) && player.isPlaying) consecutiveErrors = 0
            publish()
            val station = player.currentMediaItem?.takeIf { it.isRadio() }
            watchdog.update(
                waiting = station != null && player.playWhenReady && player.playbackState == Player.STATE_BUFFERING,
                itemKey = station?.mediaId,
            )
        }

        override fun onPlayerError(error: PlaybackException) {
            val c = controller ?: return
            if (c.currentMediaItem?.isRadio() == true) {
                // A station that drops is not skipped: playback stops and the list stays (AC-39).
                stationFailed()
                return
            }
            val title = c.currentMediaItem?.mediaMetadata?.title?.toString().orEmpty()
            _events.tryEmit(PlaybackEvent.TrackUnreadable(title))
            consecutiveErrors++
            // UC-03 A1: skip to the next track; stop when none is left or every track has failed.
            if (c.hasNextMediaItem() && consecutiveErrors < c.mediaItemCount) {
                c.seekToNextMediaItem()
                c.prepare()
                c.play()
            } else {
                c.stop()
            }
        }
    }

    private fun stationFailed() {
        val c = controller ?: return
        val title = c.currentMediaItem?.mediaMetadata?.title?.toString().orEmpty()
        watchdog.cancel()
        c.stop()
        _events.tryEmit(PlaybackEvent.StreamUnavailable(title))
    }

    /** A station is live even when the stream reports no live window (a plain Icecast stream does not). */
    private fun MediaController.isLive(): Boolean = isCurrentMediaItemLive || currentMediaItem?.isRadio() == true

    private fun publish() {
        val c = controller ?: return
        val track = c.currentMediaItem?.toTrack()
        val live = c.isLive()
        val duration = if (live) 0L else c.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: track?.durationMs ?: 0L
        _state.value = PlayerState(
            track = track,
            isPlaying = c.playWhenReady && (c.playbackState == Player.STATE_READY || c.playbackState == Player.STATE_BUFFERING),
            positionMs = c.currentPosition.coerceAtLeast(0),
            durationMs = duration,
            shuffle = c.shuffleModeEnabled,
            repeat = when (c.repeatMode) {
                Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                else -> RepeatMode.OFF
            },
            queueIndex = c.currentMediaItemIndex,
            queueSize = c.mediaItemCount,
            isLive = live,
            isBuffering = c.playbackState == Player.STATE_BUFFERING,
        )
    }

    private companion object {
        const val POSITION_TICK_MS = 500L

        /** NFR-N1: a station must start within 10 s and may stall for at most 10 s. */
        const val LIVE_TIMEOUT_MS = 10_000L
        const val EVENT_BUFFER = 8
    }
}
