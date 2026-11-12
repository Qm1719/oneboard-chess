package com.phubv.oneboard.ui.puzzle

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phubv.oneboard.R
import com.phubv.oneboard.domain.model.PuzzleStats
import com.phubv.oneboard.ui.common.OneBoardTopBar
import com.phubv.oneboard.ui.common.Skeleton

@Composable
fun ThemesRoute(onBack: () -> Unit, viewModel: ThemesViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ThemesScreen(state = state, onChoose = viewModel::choose, onBack = onBack)
}

/** S07: the stats card, then "All themes" and the 15 themes with their puzzle counts (AC-18, AC-19). */
@Composable
fun ThemesScreen(state: ThemesUiState, onChoose: (String?) -> Unit, onBack: () -> Unit) {
    Scaffold(topBar = { OneBoardTopBar(title = stringResource(R.string.themes_title), onBack = onBack) }) { inner ->
        when (state) {
            ThemesUiState.Loading -> LoadingThemes(Modifier.padding(inner))
            is ThemesUiState.Content -> LazyColumn(
                modifier = Modifier.fillMaxSize().padding(inner),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item { StatsCard(state.stats) }
                item {
                    ThemeRow(
                        name = stringResource(R.string.theme_all),
                        count = state.allCount,
                        selected = state.selected == null,
                        onClick = { onChoose(null) },
                    )
                }
                items(state.themes, key = { it.key }) { row ->
                    ThemeRow(
                        name = themeName(row.key),
                        count = row.count,
                        selected = state.selected == row.key,
                        onClick = { onChoose(row.key) },
                    )
                }
            }
        }
    }
}

/** Grey blocks for the card and the list while the counts are read (screens.md S07, Loading). */
@Composable
private fun LoadingThemes(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Skeleton(Modifier.fillMaxWidth().height(160.dp))
        repeat(5) { Skeleton(Modifier.fillMaxWidth().height(48.dp)) }
    }
}

@Composable
private fun StatsCard(stats: PuzzleStats) {
    Card(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (stats.hasAttempts) {
                StatLine(stringResource(R.string.stats_rating), stats.rating.toString())
                StatLine(stringResource(R.string.stats_solved), stats.puzzlesSolved.toString())
                StatLine(stringResource(R.string.stats_attempts), stats.attempts.toString())
                StatLine(
                    stringResource(R.string.stats_accuracy),
                    stringResource(R.string.stats_accuracy_value, stats.firstTryAccuracyPercent),
                )
                StatLine(stringResource(R.string.stats_streak), stats.streak.toString())
                StatLine(stringResource(R.string.stats_best_streak), stats.bestStreak.toString())
            } else {
                Text(
                    text = stringResource(R.string.stats_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun StatLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
        Text(text = value, style = MaterialTheme.typography.titleMedium)
    }
}

/** One choice of the single-choice list; the whole row is the 48 dp target. */
@Composable
private fun ThemeRow(name: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    val description = stringResource(R.string.cd_theme_row, name, count)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.clearAndSetSemantics { })
        Text(text = name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Display name of a theme key (architecture.md §7.4); a key the app does not list shows as it is. */
@Composable
internal fun themeName(key: String): String {
    val res = when (key) {
        "mateIn1" -> R.string.theme_mateIn1
        "mateIn2" -> R.string.theme_mateIn2
        "mateIn3" -> R.string.theme_mateIn3
        "fork" -> R.string.theme_fork
        "pin" -> R.string.theme_pin
        "skewer" -> R.string.theme_skewer
        "discoveredAttack" -> R.string.theme_discoveredAttack
        "doubleCheck" -> R.string.theme_doubleCheck
        "sacrifice" -> R.string.theme_sacrifice
        "deflection" -> R.string.theme_deflection
        "hangingPiece" -> R.string.theme_hangingPiece
        "trappedPiece" -> R.string.theme_trappedPiece
        "backRankMate" -> R.string.theme_backRankMate
        "promotion" -> R.string.theme_promotion
        "endgame" -> R.string.theme_endgame
        else -> return key
    }
    return stringResource(res)
}
