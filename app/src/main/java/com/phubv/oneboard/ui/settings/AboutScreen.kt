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
import androidx.annotation.StringRes
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
        sourceUrl = sourceUrl,
        onRunSelfTest = viewModel::runSelfTest,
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
 * One credit on S13: a row ([row], with [supporting] under it), and the pop-up it opens with the full
 * text ([title], [body]) and one link at the end ([link] opens [url]).
 */
internal data class Credit(
    @param:StringRes val row: Int,
    @param:StringRes val title: Int,
    @param:StringRes val body: Int,
    @param:StringRes val link: Int,
    val url: String,
    @param:StringRes val supporting: Int = R.string.about_tap_for_details,
)

/** The credits of S13 (AC-38), top group then bottom group; [sourceUrl] is the public repository. */
internal data class AboutCredits(val top: List<Credit>, val bottom: List<Credit>)

internal fun aboutCredits(sourceUrl: String) = AboutCredits(
    top = listOf(
        Credit(R.string.about_licence, R.string.about_licence_title, R.string.about_licence_body, R.string.about_licence_link,
            GPL_URL, supporting = R.string.about_copyright),
        Credit(R.string.about_source_code, R.string.about_source_title, R.string.about_source_body, R.string.about_source_link,
            sourceUrl),
    ),
    bottom = listOf(
        Credit(R.string.about_stockfish_credit, R.string.about_stockfish_title, R.string.about_stockfish_body,
            R.string.about_stockfish_link, "https://github.com/official-stockfish/Stockfish"),
        Credit(R.string.about_puzzles_credit, R.string.about_puzzles_title, R.string.about_puzzles_body,
            R.string.about_puzzles_link, "https://database.lichess.org/#puzzles"),
        Credit(R.string.about_jamendo_credit, R.string.about_jamendo_title, R.string.about_jamendo_body,
            R.string.about_jamendo_link, "https://www.jamendo.com"),
        Credit(R.string.about_radio_credit, R.string.about_radio_title, R.string.about_radio_body,
            R.string.about_radio_link, "https://www.radio-browser.info"),
        Credit(R.string.about_other_credits, R.string.about_other_credits, R.string.about_other_body,
            R.string.about_other_link, CC0_URL),
    ),
)

/** The notices pop-up; shown last, after the music credits. */
internal fun noticesCredit(sourceUrl: String) = Credit(
    R.string.about_notices, R.string.about_notices, R.string.about_notices_body, R.string.about_notices_link,
    "$sourceUrl/blob/main/THIRD_PARTY_NOTICES.md",
)

internal const val GPL_URL = "https://www.gnu.org/licenses/gpl-3.0.html"
internal const val CC0_URL = "https://creativecommons.org/publicdomain/zero/1.0/"

/**
 * S13. Every credit row opens a pop-up with its full text and one link at the end, like the music
 * credits (AC-20, AC-38).
 */
@Composable
fun AboutScreen(
    state: AboutUiState,
    sourceUrl: String,
    onBack: () -> Unit,
    onRunSelfTest: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val credits = remember(sourceUrl) { aboutCredits(sourceUrl) }
    val notices = remember(sourceUrl) { noticesCredit(sourceUrl) }
    var open by remember { mutableStateOf<Credit?>(null) }
    open?.let { credit -> CreditDialog(credit, onOpenUrl, onDismiss = { open = null }) }
    Scaffold(topBar = { OneBoardTopBar(title = stringResource(R.string.about_title), onBack = onBack) }) { inner ->
        Column(Modifier.fillMaxSize().padding(inner).verticalScroll(rememberScrollState())) {
            ListItem(
                headlineContent = { Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge) },
                supportingContent = { Text(stringResource(R.string.about_app_version, BuildConfig.VERSION_NAME)) },
            )
            credits.top.forEach { CreditRow(it) { open = it } }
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

            credits.bottom.forEach { CreditRow(it) { open = it } }
            MusicCredits(state.musicCredits, onOpenUrl)
            CreditRow(notices) { open = notices }
        }
    }
}

@Composable
private fun CreditRow(credit: Credit, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(credit.row)) },
        supportingContent = { Text(stringResource(credit.supporting)) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

/** The full text of [credit], its link written out at the end, and one button that opens it. */
@Composable
private fun CreditDialog(credit: Credit, onOpenUrl: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(credit.title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(credit.body))
                Text(credit.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        },
        confirmButton = { TextButton(onClick = { onOpenUrl(credit.url) }) { Text(stringResource(credit.link)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.about_close)) } },
    )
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
