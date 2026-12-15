package com.phubv.oneboard.ui.music

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phubv.oneboard.R
import com.phubv.oneboard.domain.model.PlaybackEvent
import com.phubv.oneboard.domain.model.Track
import com.phubv.oneboard.ui.common.MusicNoteIcon
import com.phubv.oneboard.ui.common.OneBoardTopBar
import com.phubv.oneboard.ui.common.ScrollingText
import com.phubv.oneboard.ui.common.StateKind
import com.phubv.oneboard.ui.common.StateMessage

private val AudioPermissionName: String
    get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

/**
 * S08 with its tabs. The audio permission is asked here, when the user taps "Allow access" on the
 * "On this device" tab, never at launch (AC-21). The notification permission (Android 13+) is asked
 * once, when the first track starts; playback does not wait for it (AC-23).
 */
@Composable
fun MusicRoute(onBack: () -> Unit, onOpenCredits: () -> Unit, viewModel: MusicViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val snackbar = remember { SnackbarHostState() }

    val audioLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val result = when {
            granted -> AudioPermission.Granted
            // After a refusal the system only offers the dialog again while it would show a rationale.
            context.findActivity()?.let { ActivityCompat.shouldShowRequestPermissionRationale(it, AudioPermissionName) } == true ->
                AudioPermission.Denied
            else -> AudioPermission.PermanentlyDenied
        }
        viewModel.onEvent(MusicEvent.PermissionChanged(result))
    }
    var notificationAsked by rememberSaveable { mutableStateOf(false) }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    // Reading the permission on show and on return from the settings page.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (ContextCompat.checkSelfPermission(context, AudioPermissionName) == PackageManager.PERMISSION_GRANTED) {
            viewModel.onEvent(MusicEvent.PermissionChanged(AudioPermission.Granted))
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.playbackEvents.collect { event ->
            when (event) {
                is PlaybackEvent.TrackUnreadable ->
                    snackbar.showSnackbar(resources.getString(R.string.track_unreadable, event.title))
                is PlaybackEvent.StreamUnavailable ->
                    snackbar.showSnackbar(resources.getString(R.string.error_stream_unavailable))
            }
        }
    }

    fun askForNotificationsOnce() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationAsked) {
            notificationAsked = true
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!granted) notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    MusicScreen(
        state = state,
        snackbar = snackbar,
        onBack = onBack,
        onAllowAccess = { audioLauncher.launch(AudioPermissionName) },
        onOpenSettings = {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        },
        onRetry = { viewModel.onEvent(MusicEvent.Refresh) },
        onPlayIncluded = {
            viewModel.onEvent(MusicEvent.PlayIncluded(it))
            askForNotificationsOnce()
        },
        onPlayDevice = {
            viewModel.onEvent(MusicEvent.PlayDevice(it))
            askForNotificationsOnce()
        },
        onOpenCredits = onOpenCredits,
        online = { OnlineRoute(onPlaybackStarted = ::askForNotificationsOnce) },
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private enum class MusicTab(val title: Int) {
    Included(R.string.music_tab_included),
    Device(R.string.music_tab_device),
    Online(R.string.music_tab_online),
}

@Composable
fun MusicScreen(
    state: MusicUiState,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onAllowAccess: () -> Unit,
    onOpenSettings: () -> Unit,
    onRetry: () -> Unit,
    onPlayIncluded: (Int) -> Unit,
    onPlayDevice: (Int) -> Unit,
    onOpenCredits: () -> Unit,
    online: @Composable () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(MusicTab.Included.ordinal) }
    Scaffold(
        topBar = { OneBoardTopBar(title = stringResource(R.string.music_title), onBack = onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { inner ->
        Column(Modifier.fillMaxSize().padding(inner)) {
            TabRow(selectedTabIndex = tab) {
                MusicTab.entries.forEach { entry ->
                    Tab(
                        selected = tab == entry.ordinal,
                        onClick = { tab = entry.ordinal },
                        text = { Text(stringResource(entry.title)) },
                    )
                }
            }
            Box(Modifier.fillMaxSize()) {
                when (MusicTab.entries[tab]) {
                    MusicTab.Included -> IncludedTab(state.included, onPlayIncluded, onOpenCredits)
                    MusicTab.Device -> DeviceTab(state.device, onAllowAccess, onOpenSettings, onRetry, onPlayDevice)
                    MusicTab.Online -> online()
                }
            }
        }
    }
}

@Composable
private fun IncludedTab(tracks: List<Track>, onPlay: (Int) -> Unit, onOpenCredits: () -> Unit) {
    if (tracks.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            StateMessage(kind = StateKind.Empty, title = stringResource(R.string.music_included_empty))
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { TrackList(tracks, onPlay) }
            // screens.md S08: footer link to the credits (S13).
            TextButton(onClick = onOpenCredits, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text(stringResource(R.string.music_credits_link))
            }
        }
    }
}

@Composable
private fun DeviceTab(
    state: DeviceState,
    onAllowAccess: () -> Unit,
    onOpenSettings: () -> Unit,
    onRetry: () -> Unit,
    onPlay: (Int) -> Unit,
) {
    when (state) {
        DeviceState.NotAsked -> Centered {
            StateMessage(
                kind = StateKind.Empty,
                title = stringResource(R.string.music_device_intro),
                actionLabel = stringResource(R.string.music_allow),
                onAction = onAllowAccess,
            )
        }
        is DeviceState.PermissionDenied -> Centered {
            if (state.permanent) {
                StateMessage(
                    kind = StateKind.Error,
                    title = stringResource(R.string.music_denied_permanent),
                    actionLabel = stringResource(R.string.music_open_settings),
                    onAction = onOpenSettings,
                )
            } else {
                StateMessage(
                    kind = StateKind.Error,
                    title = stringResource(R.string.music_denied),
                    actionLabel = stringResource(R.string.music_grant),
                    onAction = onAllowAccess,
                )
            }
        }
        DeviceState.Loading -> Centered {
            StateMessage(kind = StateKind.Loading, title = stringResource(R.string.music_loading))
        }
        DeviceState.Empty -> Centered {
            StateMessage(kind = StateKind.Empty, title = stringResource(R.string.music_empty))
        }
        is DeviceState.Error -> Centered {
            StateMessage(
                kind = StateKind.Error,
                title = stringResource(R.string.error_scan),
                actionLabel = stringResource(R.string.common_retry),
                onAction = onRetry,
            )
        }
        is DeviceState.Content -> Column(Modifier.fillMaxSize()) {
            if (state.refreshing) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(
                    text = stringResource(R.string.music_updating),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            if (state.scanFailed) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.error_scan),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onRetry) { Text(stringResource(R.string.common_retry)) }
                }
            }
            Text(
                text = pluralStringResource(R.plurals.music_track_count, state.tracks.size, state.tracks.size),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            TrackList(state.tracks, onPlay)
        }
    }
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun TrackList(tracks: List<Track>, onPlay: (Int) -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) {
        itemsIndexed(tracks, key = { _, track -> track.id }) { index, track ->
            TrackRow(track, onClick = { onPlay(index) })
        }
    }
}

@Composable
private fun TrackRow(track: Track, onClick: () -> Unit) {
    val artist = track.artist ?: stringResource(R.string.unknown_artist)
    val duration = formatDuration(track.durationMs)
    val description = stringResource(R.string.cd_library_track, track.title, artist, duration)
    ListItem(
        headlineContent = { ScrollingText(track.title) },
        supportingContent = { Text(artist, maxLines = 1) },
        leadingContent = { ArtPlaceholder(Modifier.size(48.dp)) },
        trailingContent = { Text(duration, style = MaterialTheme.typography.bodySmall) },
        modifier = Modifier
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description },
    )
}

/** Stand-in for album art: no image library is approved yet, so every track shows this. */
@Composable
internal fun ArtPlaceholder(modifier: Modifier = Modifier, iconSize: Dp = 24.dp) {
    Box(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = MusicNoteIcon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(iconSize),
        )
    }
}
