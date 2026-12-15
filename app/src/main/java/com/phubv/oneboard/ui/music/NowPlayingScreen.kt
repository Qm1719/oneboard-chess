package com.phubv.oneboard.ui.music

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phubv.oneboard.R
import com.phubv.oneboard.domain.model.PlaybackEvent
import com.phubv.oneboard.domain.model.PlayerState
import com.phubv.oneboard.domain.model.RepeatMode
import com.phubv.oneboard.domain.model.Track
import com.phubv.oneboard.domain.model.TrackOrigin
import com.phubv.oneboard.ui.common.NextIcon
import com.phubv.oneboard.ui.common.OneBoardTopBar
import com.phubv.oneboard.ui.common.PauseIcon
import com.phubv.oneboard.ui.common.PlayIcon
import com.phubv.oneboard.ui.common.PreviousIcon
import com.phubv.oneboard.ui.common.RepeatIcon
import com.phubv.oneboard.ui.common.RepeatOneIcon
import com.phubv.oneboard.ui.common.ScrollingText
import com.phubv.oneboard.ui.common.ShuffleIcon
import com.phubv.oneboard.ui.common.StateKind
import com.phubv.oneboard.ui.common.StateMessage

/** S09. Shows the one player; opens from the mini player. */
@Composable
fun NowPlayingRoute(onBack: () -> Unit, viewModel: NowPlayingViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is PlaybackEvent.TrackUnreadable ->
                    snackbar.showSnackbar(resources.getString(R.string.track_unreadable, event.title))
                is PlaybackEvent.StreamUnavailable ->
                    snackbar.showSnackbar(resources.getString(R.string.error_stream_unavailable))
            }
        }
    }
    NowPlayingScreen(
        state = state,
        snackbar = snackbar,
        onBack = onBack,
        onPlayPause = viewModel::togglePlayPause,
        onNext = viewModel::next,
        onPrevious = viewModel::previous,
        onSeek = viewModel::seekTo,
        onShuffle = viewModel::toggleShuffle,
        onRepeat = viewModel::cycleRepeat,
    )
}

@Composable
fun NowPlayingScreen(
    state: PlayerState,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
) {
    Scaffold(
        topBar = { OneBoardTopBar(title = stringResource(R.string.now_playing_title), onBack = onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { inner ->
        val track = state.track
        if (track == null) {
            Box(Modifier.fillMaxSize().padding(inner), contentAlignment = Alignment.Center) {
                StateMessage(kind = StateKind.Empty, title = stringResource(R.string.now_playing_empty))
            }
            return@Scaffold
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(inner).padding(horizontal = 16.dp)) {
            val landscape = maxWidth > maxHeight
            val art = @Composable { modifier: Modifier ->
                RemoteArt(track.artworkUrl, modifier = modifier.aspectRatio(1f), iconSize = 96.dp)
            }
            val details = @Composable {
                Details(state, onPlayPause, onNext, onPrevious, onSeek, onShuffle, onRepeat)
            }
            if (landscape) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                    art(Modifier.weight(1f))
                    Box(Modifier.weight(1f)) { details() }
                }
            } else {
                // The art shrinks first at large font sizes (it takes the leftover height); the rest scrolls if needed.
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    art(Modifier.widthIn(max = 296.dp).fillMaxWidth().padding(top = 8.dp))
                    details()
                }
            }
        }
    }
}

@Composable
private fun Details(
    state: PlayerState,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
) {
    val track = checkNotNull(state.track)
    val radio = track.origin == TrackOrigin.RADIO
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column {
            ScrollingText(track.title, style = MaterialTheme.typography.headlineSmall)
            // A station has no artist: its subtitle is "US · MP3 · 128 kbps" (screens.md S09).
            Text(
                text = if (radio) {
                    radioDetail(track.countryCode, track.codec, track.bitrateKbps)
                } else {
                    track.artist ?: stringResource(R.string.unknown_artist)
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (track.origin == TrackOrigin.ONLINE) OnlineCredit(track)
        // A live station has no seek bar and no times, only the chip (AC-39).
        if (state.isLive) {
            LiveChip(Modifier.align(Alignment.CenterHorizontally))
        } else {
            SeekBar(state, onSeek)
        }
        Controls(state, onPlayPause, onNext, onPrevious, onShuffle, onRepeat)
    }
}

/** Jamendo's terms: credit the artist and Jamendo, show the licence, link to the track page (AC-27). */
@Composable
private fun OnlineCredit(track: Track) {
    val uriHandler = LocalUriHandler.current
    Column {
        track.creditLine?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            track.licenseUrl?.let { url ->
                TextButton(onClick = { runCatching { uriHandler.openUri(url) } }) {
                    Text(stringResource(R.string.player_licence_link))
                }
            }
            track.pageUrl?.let { url ->
                TextButton(onClick = { runCatching { uriHandler.openUri(url) } }) {
                    Text(stringResource(R.string.player_view_on_jamendo))
                }
            }
        }
    }
}

@Composable
private fun SeekBar(state: PlayerState, onSeek: (Long) -> Unit) {
    val enabled = !state.isLive && state.durationMs > 0
    var dragging by remember { mutableStateOf<Float?>(null) }
    val fraction = dragging ?: if (state.durationMs > 0) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
    val seekDescription = stringResource(R.string.cd_seek_bar)
    val shownPosition = dragging?.let { (it * state.durationMs).toLong() } ?: state.positionMs
    Column {
        Slider(
            value = fraction,
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { onSeek((it * state.durationMs).toLong()) }
                dragging = null
            },
            enabled = enabled,
            modifier = Modifier.semantics {
                contentDescription = seekDescription
                stateDescription = formatDuration(shownPosition)
            },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatDuration(shownPosition), style = MaterialTheme.typography.labelMedium)
            Text(formatDuration(state.durationMs), style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun Controls(
    state: PlayerState,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        // Shuffle and repeat make no sense for a list of live stations (screens.md S09).
        if (!state.isLive) {
            ToggleIcon(
                icon = ShuffleIcon,
                description = stringResource(R.string.player_shuffle),
                stateText = stringResource(if (state.shuffle) R.string.player_state_on else R.string.player_state_off),
                active = state.shuffle,
                onClick = onShuffle,
            )
        }
        IconButton(onClick = onPrevious, modifier = Modifier.size(56.dp)) {
            Icon(PreviousIcon, contentDescription = stringResource(R.string.player_previous), modifier = Modifier.size(32.dp))
        }
        FilledIconButton(onClick = onPlayPause, modifier = Modifier.size(80.dp)) {
            Icon(
                imageVector = if (state.isPlaying) PauseIcon else PlayIcon,
                contentDescription = stringResource(if (state.isPlaying) R.string.player_pause else R.string.player_play),
                modifier = Modifier.size(40.dp),
            )
        }
        IconButton(onClick = onNext, modifier = Modifier.size(56.dp)) {
            Icon(NextIcon, contentDescription = stringResource(R.string.player_next), modifier = Modifier.size(32.dp))
        }
        if (!state.isLive) {
            ToggleIcon(
                icon = if (state.repeat == RepeatMode.ONE) RepeatOneIcon else RepeatIcon,
                description = stringResource(R.string.player_repeat),
                stateText = stringResource(
                    when (state.repeat) {
                        RepeatMode.OFF -> R.string.player_repeat_off
                        RepeatMode.ALL -> R.string.player_repeat_all
                        RepeatMode.ONE -> R.string.player_repeat_one
                    },
                ),
                active = state.repeat != RepeatMode.OFF,
                onClick = onRepeat,
            )
        }
    }
}

@Composable
private fun ToggleIcon(
    icon: ImageVector,
    description: String,
    stateText: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(48.dp).semantics { stateDescription = stateText },
        colors = if (active) {
            IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
        } else {
            IconButtonDefaults.iconButtonColors()
        },
    ) {
        Icon(icon, contentDescription = description)
    }
}
