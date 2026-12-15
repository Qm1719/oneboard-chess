package com.phubv.oneboard.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phubv.oneboard.R
import com.phubv.oneboard.domain.model.PlayerState
import com.phubv.oneboard.domain.usecase.music.ControlPlaybackUseCase
import com.phubv.oneboard.domain.usecase.music.ObservePlaybackStateUseCase
import com.phubv.oneboard.ui.music.ArtPlaceholder
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

@HiltViewModel
class MiniPlayerViewModel @Inject constructor(
    observePlayback: ObservePlaybackStateUseCase,
    private val control: ControlPlaybackUseCase,
) : ViewModel() {
    val state: StateFlow<PlayerState> = observePlayback.state
    fun togglePlayPause() = control.togglePlayPause()
    fun next() = control.next()
    fun previous() = control.previous()
}

/**
 * S10 around a screen (architecture.md §8.2): [content] fills the space and the 64 dp mini player sits
 * under it while a track is loaded. Nothing is drawn without a track, so screens look the same as
 * before. The system bar inset is handled once, by the mini player, and removed from [content].
 */
@Composable
fun MiniPlayerHost(
    onOpenNowPlaying: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MiniPlayerViewModel = hiltViewModel(),
    content: @Composable () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val track = state.track
    Column(modifier.fillMaxSize()) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .then(if (track != null) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier),
        ) { content() }
        if (track != null) {
            MiniPlayer(
                state = state,
                title = track.title,
                artist = track.artist ?: stringResource(R.string.unknown_artist),
                onOpen = onOpenNowPlaying,
                onPlayPause = viewModel::togglePlayPause,
                onNext = viewModel::next,
                onPrevious = viewModel::previous,
            )
        }
    }
}

@Composable
private fun MiniPlayer(
    state: PlayerState,
    title: String,
    artist: String,
    onOpen: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
) {
    val openDescription = stringResource(R.string.cd_mini_player, title)
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        Column {
            val progress = if (state.durationMs > 0 && !state.isLive) {
                (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)
            } else {
                0f
            }
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 62.dp)
                        .clickable(onClick = onOpen)
                        .semantics(mergeDescendants = true) { contentDescription = openDescription },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ArtPlaceholder(Modifier.size(40.dp))
                    Column(Modifier.padding(start = 12.dp)) {
                        ScrollingText(title, style = MaterialTheme.typography.titleSmall)
                        Text(
                            artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                // Previous and next change the song (or station) from any screen, as on Now Playing.
                IconButton(onClick = onPrevious, modifier = Modifier.size(48.dp)) {
                    Icon(PreviousIcon, contentDescription = stringResource(R.string.player_previous))
                }
                IconButton(onClick = onPlayPause, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = if (state.isPlaying) PauseIcon else PlayIcon,
                        contentDescription = stringResource(if (state.isPlaying) R.string.player_pause else R.string.player_play),
                    )
                }
                IconButton(onClick = onNext, modifier = Modifier.size(48.dp)) {
                    Icon(NextIcon, contentDescription = stringResource(R.string.player_next))
                }
            }
        }
    }
}
