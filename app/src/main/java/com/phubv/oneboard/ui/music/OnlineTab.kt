package com.phubv.oneboard.ui.music

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.phubv.oneboard.R
import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.RadioStation
import com.phubv.oneboard.domain.model.Track
import com.phubv.oneboard.ui.common.CheckIcon
import com.phubv.oneboard.ui.common.ScrollingText
import com.phubv.oneboard.ui.common.StateKind
import com.phubv.oneboard.ui.common.StateMessage

/** The tag chips of screens.md S11: Radio Browser tag (also the Jamendo search word), then its label. */
private val RadioTags = listOf(
    "lofi" to R.string.radio_tag_lofi,
    "classical" to R.string.radio_tag_classical,
    "jazz" to R.string.radio_tag_jazz,
    "ambient" to R.string.radio_tag_ambient,
    "piano" to R.string.radio_tag_piano,
    "chillout" to R.string.radio_tag_chillout,
)

/** S11 inside the "Online" tab of S08. [onPlaybackStarted] lets the music screen ask for the notification permission once. */
@Composable
fun OnlineRoute(onPlaybackStarted: () -> Unit, viewModel: OnlineViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.onEvent(OnlineEvent.Opened) }
    OnlineTab(state = state, onEvent = viewModel::onEvent, onPlaybackStarted = onPlaybackStarted)
}

@Composable
fun OnlineTab(state: OnlineUiState, onEvent: (OnlineEvent) -> Unit, onPlaybackStarted: () -> Unit) {
    var segment by rememberSaveable { mutableIntStateOf(0) }
    var songQuery by rememberSaveable { mutableStateOf("") }
    var stationQuery by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    Column(Modifier.fillMaxSize()) {
        val labels = listOf(R.string.online_segment_songs, R.string.online_segment_radio)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            labels.forEachIndexed { index, label ->
                SegmentedButton(
                    selected = segment == index,
                    onClick = { segment = index },
                    shape = SegmentedButtonDefaults.itemShape(index, labels.size),
                ) { Text(stringResource(label)) }
            }
        }
        if (segment == 0) {
            SongsPanel(
                state = state.songs,
                selectedTag = state.selectedSongTag,
                query = songQuery,
                onQueryChange = { songQuery = it },
                onSearch = { submit(focus, songQuery) { onEvent(OnlineEvent.SearchSongs(songQuery)) } },
                onTag = {
                    songQuery = ""
                    onEvent(OnlineEvent.ChooseSongTag(it))
                },
                onRetry = { onEvent(OnlineEvent.RetrySongs) },
                onPlay = {
                    onEvent(OnlineEvent.PlaySong(it))
                    onPlaybackStarted()
                },
            )
        } else {
            RadioPanel(
                state = state.radio,
                selectedTag = state.selectedTag,
                query = stationQuery,
                onQueryChange = { stationQuery = it },
                onSearch = { submit(focus, stationQuery) { onEvent(OnlineEvent.SearchRadio(stationQuery)) } },
                onTag = {
                    stationQuery = ""
                    onEvent(OnlineEvent.ChooseTag(it))
                },
                onRetry = { onEvent(OnlineEvent.RetryRadio) },
                onPlay = {
                    onEvent(OnlineEvent.PlayStation(it))
                    onPlaybackStarted()
                },
            )
        }
    }
}

/** A blank query cannot be submitted (AC-27). */
private fun submit(focus: FocusManager, query: String, send: () -> Unit) {
    if (query.isBlank()) return
    focus.clearFocus()
    send()
}

@Composable
private fun SearchField(
    value: String,
    hint: String,
    onValueChange: (String) -> Unit,
    onSearch: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(hint) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            modifier = Modifier.weight(1f),
        )
        Button(onClick = onSearch, enabled = value.isNotBlank()) { Text(stringResource(R.string.online_search)) }
    }
}

@Composable
private fun SongsPanel(
    state: SongsState,
    selectedTag: String?,
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onTag: (String) -> Unit,
    onRetry: () -> Unit,
    onPlay: (Int) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        // Without a key there is nothing to search: the field would only invite a dead end.
        if (state != SongsState.NotSetUp) {
            TagChips(selectedTag, onTag)
            SearchField(query, stringResource(R.string.online_songs_hint), onQueryChange, onSearch)
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            when (state) {
                SongsState.Idle -> StateMessage(StateKind.Empty, stringResource(R.string.online_songs_idle))
                SongsState.NotSetUp -> StateMessage(StateKind.Empty, stringResource(R.string.online_songs_not_set_up))
                SongsState.Loading -> StateMessage(StateKind.Loading, stringResource(R.string.online_loading))
                SongsState.Empty -> StateMessage(StateKind.Empty, stringResource(R.string.online_songs_empty))
                is SongsState.Error -> OnlineError(state.error, onRetry)
                is SongsState.Results -> LazyColumn(Modifier.fillMaxSize()) {
                    itemsIndexed(state.tracks, key = { _, track -> track.id }) { index, track ->
                        SongRow(track, onClick = { onPlay(index) })
                    }
                    item {
                        Text(
                            text = stringResource(R.string.online_songs_footer),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RadioPanel(
    state: RadioState,
    selectedTag: String?,
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onTag: (String) -> Unit,
    onRetry: () -> Unit,
    onPlay: (Int) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        TagChips(selectedTag, onTag)
        SearchField(query, stringResource(R.string.online_radio_hint), onQueryChange, onSearch)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            when (state) {
                RadioState.Idle -> StateMessage(StateKind.Empty, stringResource(R.string.online_radio_idle))
                RadioState.Loading -> StateMessage(StateKind.Loading, stringResource(R.string.online_loading))
                RadioState.Empty -> StateMessage(StateKind.Empty, stringResource(R.string.online_radio_empty))
                is RadioState.Error -> OnlineError(state.error, onRetry)
                is RadioState.Results -> LazyColumn(Modifier.fillMaxSize()) {
                    itemsIndexed(state.stations, key = { _, station -> station.uuid }) { index, station ->
                        StationRow(station, onClick = { onPlay(index) })
                    }
                }
            }
        }
    }
}

/** The style chips (lofi, classical, …), shared by Songs and Radio. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagChips(selectedTag: String?, onTag: (String) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadioTags.forEach { (tag, label) ->
            val selected = selectedTag == tag
            FilterChip(
                selected = selected,
                onClick = { onTag(tag) },
                label = { Text(stringResource(label)) },
                // A checkmark as well as the fill, so the choice does not rely on colour (lecture K-54).
                leadingIcon = if (selected) {
                    { Icon(CheckIcon, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                } else {
                    null
                },
            )
        }
    }
}

/** Offline, timeout, rate limit and service errors of S11, each with Retry (screens.md S11). */
@Composable
private fun OnlineError(error: AppError, onRetry: () -> Unit) {
    val title = when (error) {
        AppError.Offline -> R.string.error_offline
        AppError.Timeout -> R.string.error_timeout
        AppError.RateLimited -> R.string.error_rate_limited
        else -> R.string.error_service
    }
    StateMessage(
        kind = StateKind.Error,
        title = stringResource(title),
        actionLabel = stringResource(R.string.common_retry),
        onAction = onRetry,
    )
}

@Composable
private fun SongRow(track: Track, onClick: () -> Unit) {
    val artist = track.artist ?: stringResource(R.string.unknown_artist)
    val duration = formatDuration(track.durationMs)
    val description = stringResource(R.string.cd_library_track, track.title, artist, duration)
    ListItem(
        headlineContent = { ScrollingText(track.title) },
        supportingContent = { Text(track.creditLine ?: artist, maxLines = 1) },
        leadingContent = { RemoteArt(track.artworkUrl, Modifier.size(48.dp)) },
        trailingContent = { Text(duration, style = MaterialTheme.typography.bodySmall) },
        modifier = Modifier
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description },
    )
}

@Composable
private fun StationRow(station: RadioStation, onClick: () -> Unit) {
    val detail = radioDetail(station.countryCode, station.codec, station.bitrateKbps)
    val description = stringResource(R.string.cd_radio_station, station.name, detail)
    ListItem(
        headlineContent = { ScrollingText(station.name) },
        supportingContent = { Text(detail, maxLines = 1) },
        leadingContent = { RemoteArt(station.iconUrl, Modifier.size(48.dp)) },
        trailingContent = { LiveChip() },
        modifier = Modifier
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description },
    )
}

/** "US · MP3 · 128 kbps"; the country is left out when the station has none. */
@Composable
internal fun radioDetail(countryCode: String?, codec: String?, bitrateKbps: Int): String = when {
    countryCode != null -> stringResource(R.string.radio_row_detail, countryCode, codec.orEmpty(), bitrateKbps)
    else -> stringResource(R.string.radio_row_detail_no_country, codec.orEmpty(), bitrateKbps)
}

/** The "Live" chip of a station row and of Now Playing (screens.md S09, S11). */
@Composable
internal fun LiveChip(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.player_live_chip),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

/** Artwork from [url], over the music-note placeholder that shows while it loads or when there is none. */
@Composable
internal fun RemoteArt(url: String?, modifier: Modifier = Modifier, iconSize: Dp = 24.dp) {
    Box(modifier) {
        ArtPlaceholder(Modifier.matchParentSize(), iconSize)
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize().clip(MaterialTheme.shapes.small),
            )
        }
    }
}
