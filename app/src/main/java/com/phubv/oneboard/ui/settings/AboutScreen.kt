package com.phubv.oneboard.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phubv.oneboard.BuildConfig
import com.phubv.oneboard.R
import com.phubv.oneboard.domain.model.StrongEval
import com.phubv.oneboard.domain.model.Track
import com.phubv.oneboard.ui.common.OneBoardTopBar

@Composable
fun AboutRoute(onBack: () -> Unit, viewModel: AboutViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val sourceUrl = stringResource(R.string.about_source_url)
    AboutScreen(
        state = state,
        onBack = onBack,
        onRunSelfTest = viewModel::runSelfTest,
        onOpenSource = { context.openUrl(sourceUrl) },
        onOpenLicence = { context.openUrl("$sourceUrl/blob/main/LICENSE") },
        onOpenNotices = { context.openUrl("$sourceUrl/blob/main/THIRD_PARTY_NOTICES.md") },
        onOpenUrl = { context.openUrl(it) },
    )
}

/** Opens a link in the browser; a device without one just does nothing. */
private fun Context.openUrl(url: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        // No browser installed.
    }
}

/**
 * S13. Lists the music credits of the included tracks (AC-20). The T20 credit lines (Jamendo, Radio
 * Browser) are added by that task (see "Handover notes" in TASKS.md).
 */
@Composable
fun AboutScreen(
    state: AboutUiState,
    onBack: () -> Unit,
    onRunSelfTest: () -> Unit,
    onOpenSource: () -> Unit,
    onOpenLicence: () -> Unit,
    onOpenNotices: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    Scaffold(topBar = { OneBoardTopBar(title = stringResource(R.string.about_title), onBack = onBack) }) { inner ->
        Column(Modifier.fillMaxSize().padding(inner).verticalScroll(rememberScrollState())) {
            ListItem(
                headlineContent = { Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge) },
                supportingContent = { Text(stringResource(R.string.about_app_version, BuildConfig.VERSION_NAME)) },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.about_licence)) },
                supportingContent = { Text(stringResource(R.string.about_stockfish_credit)) },
            )
            ListItem(headlineContent = { Text(stringResource(R.string.about_view_licence)) }, modifier = Modifier.clickable(onClick = onOpenLicence))
            ListItem(headlineContent = { Text(stringResource(R.string.about_source_code)) }, modifier = Modifier.clickable(onClick = onOpenSource))
            HorizontalDivider()

            ListItem(
                headlineContent = {
                    Text(
                        when (val engine = state.engine) {
                            EngineVersion.Loading -> stringResource(R.string.about_engine_version_loading)
                            is EngineVersion.Known -> stringResource(R.string.about_engine_version, engine.text)
                            EngineVersion.Unavailable -> stringResource(R.string.about_engine_unavailable)
                        },
                    )
                },
                supportingContent = { Text(stringResource(R.string.about_nnue_status, nnueText(state.strongEval))) },
            )
            SelfTest(state.selfTest, onRunSelfTest)
            HorizontalDivider()

            ListItem(headlineContent = { Text(stringResource(R.string.about_puzzles_credit)) })
            ListItem(headlineContent = { Text(stringResource(R.string.about_jamendo_credit)) })
            ListItem(headlineContent = { Text(stringResource(R.string.about_radio_credit)) })
            MusicCredits(state.musicCredits, onOpenUrl)
            ListItem(headlineContent = { Text(stringResource(R.string.about_notices)) }, modifier = Modifier.clickable(onClick = onOpenNotices))
        }
    }
}

/** Title, artist, licence and source of every included track, with the attribution text each author asks for. */
@Composable
private fun MusicCredits(tracks: List<Track>, onOpenUrl: (String) -> Unit) {
    if (tracks.isEmpty()) return
    ListItem(
        headlineContent = { Text(stringResource(R.string.about_music_credits), style = MaterialTheme.typography.titleMedium) },
        supportingContent = { Text(stringResource(R.string.about_music_changes)) },
    )
    for (track in tracks) {
        ListItem(
            headlineContent = {
                Text(
                    stringResource(
                        R.string.about_music_track,
                        track.title,
                        track.artist ?: stringResource(R.string.unknown_artist),
                    ),
                )
            },
            supportingContent = {
                Column {
                    track.creditLine?.let { Text(it) }
                    track.licenseUrl?.let { url ->
                        Text(stringResource(R.string.about_music_licence, licenceNameRes(url)?.let { stringResource(it) } ?: url))
                    }
                }
            },
            trailingContent = track.licenseUrl?.let { url ->
                { TextButton(onClick = { onOpenUrl(url) }) { Text(stringResource(R.string.about_music_licence_link)) } }
            },
            modifier = track.pageUrl?.let { url -> Modifier.clickable { onOpenUrl(url) } } ?: Modifier,
        )
    }
}

/** The short name (string resource) of a licence link of the included tracks; null for any other link. */
internal fun licenceNameRes(licenseUrl: String): Int? = when {
    "creativecommons.org/licenses/by/4.0" in licenseUrl -> R.string.licence_cc_by_4
    "creativecommons.org/publicdomain/zero/1.0" in licenseUrl -> R.string.licence_cc0_1
    else -> null
}

@Composable
private fun nnueText(strongEval: StrongEval): String = stringResource(
    when (strongEval) {
        StrongEval.READY -> R.string.about_nnue_loaded
        StrongEval.UNAVAILABLE -> R.string.about_nnue_unavailable
        StrongEval.NOT_PREPARED, StrongEval.PREPARING -> R.string.about_nnue_not_set_up
    },
)

@Composable
private fun SelfTest(state: SelfTestState, onRun: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(onClick = onRun, enabled = state != SelfTestState.Running) {
            Text(stringResource(R.string.about_selftest_run))
        }
        // Announced by TalkBack when the result appears.
        Row(
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (state) {
                SelfTestState.Idle -> Unit
                SelfTestState.Running -> {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.about_selftest_running))
                }
                is SelfTestState.Passed -> Text(
                    stringResource(R.string.about_selftest_pass, state.elapsedMs),
                    color = MaterialTheme.colorScheme.primary,
                )
                is SelfTestState.Failed -> Column {
                    Text(stringResource(R.string.about_selftest_fail), color = MaterialTheme.colorScheme.error)
                    Text(
                        stringResource(R.string.about_selftest_fail_reason, state.reason),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
