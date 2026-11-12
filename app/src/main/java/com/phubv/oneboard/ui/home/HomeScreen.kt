package com.phubv.oneboard.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phubv.oneboard.R
import com.phubv.oneboard.domain.model.Game
import com.phubv.oneboard.domain.model.GameRecord
import com.phubv.oneboard.domain.model.UciMove
import com.phubv.oneboard.domain.model.UserColor
import com.phubv.oneboard.ui.common.OneBoardTopBar
import com.phubv.oneboard.ui.common.Skeleton
import com.phubv.oneboard.ui.theme.LocalBoardColors
import com.phubv.oneboard.ui.theme.OneBoardTheme

private val TileMinHeight = 120.dp
private const val SIDE_BY_SIDE_TILES_MIN_WIDTH_DP = 600

/** Decorative tile symbols (not user-facing text). U+FE0E asks for the text form of the pawn, not the emoji. */
private const val PLAY_SYMBOL = "\u265E"
private const val PUZZLES_SYMBOL = "\u265F\uFE0E"
private const val MUSIC_SYMBOL = "\u266A"
private const val SETTINGS_SYMBOL = "\u2699\uFE0E"

@Composable
fun HomeRoute(
    onPlay: () -> Unit,
    onPuzzles: () -> Unit,
    onMusic: () -> Unit,
    onSettings: () -> Unit,
    onResume: () -> Unit,
    modifier: Modifier = Modifier,
    footer: @Composable ColumnScope.() -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    HomeScreen(
        state = state,
        onPlay = onPlay,
        onPuzzles = onPuzzles,
        onMusic = onMusic,
        onSettings = onSettings,
        onResume = onResume,
        modifier = modifier,
        footer = footer,
    )
}

@Composable
fun HomeScreen(
    state: HomeUiState,
    onPlay: () -> Unit,
    onPuzzles: () -> Unit,
    onMusic: () -> Unit,
    onSettings: () -> Unit,
    onResume: () -> Unit,
    modifier: Modifier = Modifier,
    footer: @Composable ColumnScope.() -> Unit = {},
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            OneBoardTopBar(
                title = stringResource(R.string.home_title),
                actions = {
                    val settingsLabel = stringResource(R.string.cd_settings)
                    IconButton(onClick = onSettings, modifier = Modifier.semantics { contentDescription = settingsLabel }) {
                        Text(text = SETTINGS_SYMBOL, style = MaterialTheme.typography.titleLarge)
                    }
                },
            )
        },
    ) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (state) {
                HomeUiState.Loading -> Skeleton(Modifier.fillMaxWidth().height(ResumeCardHeight))
                is HomeUiState.Content -> state.resume?.let { ResumeCard(it, onResume) }
            }
            Tiles(
                puzzleRating = (state as? HomeUiState.Content)?.puzzleRating,
                onPlay = onPlay,
                onPuzzles = onPuzzles,
                onMusic = onMusic,
            )
            footer()
        }
    }
}

private val ResumeCardHeight = 88.dp

@Composable
private fun Tiles(puzzleRating: Int?, onPlay: () -> Unit, onPuzzles: () -> Unit, onMusic: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val sideBySide = maxWidth >= SIDE_BY_SIDE_TILES_MIN_WIDTH_DP.dp
        val play: @Composable (Modifier) -> Unit = {
            HomeTile(
                label = stringResource(R.string.home_play),
                symbol = PLAY_SYMBOL,
                container = MaterialTheme.colorScheme.primaryContainer,
                content = MaterialTheme.colorScheme.onPrimaryContainer,
                onClick = onPlay,
                modifier = it,
            )
        }
        val puzzles: @Composable (Modifier) -> Unit = {
            HomeTile(
                label = stringResource(R.string.home_puzzles),
                subtitle = puzzleRating?.let { r -> stringResource(R.string.home_puzzles_rating, r) },
                symbol = PUZZLES_SYMBOL,
                container = MaterialTheme.colorScheme.secondaryContainer,
                content = MaterialTheme.colorScheme.onSecondaryContainer,
                onClick = onPuzzles,
                modifier = it,
            )
        }
        val music: @Composable (Modifier) -> Unit = {
            HomeTile(
                label = stringResource(R.string.home_music),
                symbol = MUSIC_SYMBOL,
                container = MaterialTheme.colorScheme.tertiaryContainer,
                content = MaterialTheme.colorScheme.onTertiaryContainer,
                onClick = onMusic,
                modifier = it,
            )
        }
        if (sideBySide) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                play(Modifier.weight(1f))
                puzzles(Modifier.weight(1f))
                music(Modifier.weight(1f))
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                play(Modifier.fillMaxWidth())
                puzzles(Modifier.fillMaxWidth())
                music(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun HomeTile(
    label: String,
    symbol: String,
    container: Color,
    content: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    Card(
        onClick = onClick,
        modifier = modifier.heightIn(min = TileMinHeight),
        colors = CardDefaults.cardColors(containerColor = container, contentColor = content),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = TileMinHeight)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(content.copy(alpha = 0.12f))
                    .clearAndSetSemantics { },
                contentAlignment = Alignment.Center,
            ) {
                Text(text = symbol, style = MaterialTheme.typography.headlineSmall)
            }
            Column {
                Text(text = label, style = MaterialTheme.typography.titleMedium)
                if (subtitle != null) Text(text = subtitle, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun ResumeCard(game: Game, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = ResumeCardHeight),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            BoardMark(Modifier.size(56.dp))
            Column {
                Text(text = stringResource(R.string.home_resume_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    text = stringResource(R.string.home_resume_detail, game.level, game.currentMoveNumber()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Decorative 8 × 8 board pattern. It does not show the position: drawing the real one needs an
 * engine snapshot, which Home does not load yet.
 */
@Composable
private fun BoardMark(modifier: Modifier = Modifier, side: Dp = 56.dp) {
    val colors = LocalBoardColors.current
    Canvas(modifier = modifier.size(side).clip(MaterialTheme.shapes.small).clearAndSetSemantics { }) {
        val cell = size.width / 8f
        for (row in 0 until 8) for (col in 0 until 8) {
            drawRect(
                color = if ((row + col) % 2 == 0) colors.light else colors.dark,
                topLeft = Offset(col * cell, row * cell),
                size = Size(cell, cell),
            )
        }
    }
}

private fun sampleGame(moves: Int) = Game(
    id = 1,
    record = GameRecord(
        GameRecord.START_FEN,
        List(moves) { UciMove(if (it % 2 == 0) "e2e4" else "e7e5") },
    ),
    userColor = UserColor.WHITE,
    level = 5,
    result = null,
    endReason = null,
    createdAt = 0,
    updatedAt = 0,
)

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun HomeResumePreview() = OneBoardTheme(darkTheme = false) {
    HomeScreen(HomeUiState.Content(resume = sampleGame(27), puzzleRating = 1240), {}, {}, {}, {}, {})
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun HomeLoadingPreview() = OneBoardTheme(darkTheme = true) {
    HomeScreen(HomeUiState.Loading, {}, {}, {}, {}, {})
}

@Preview(showBackground = true, widthDp = 840, heightDp = 400)
@Composable
private fun HomeLandscapePreview() = OneBoardTheme(darkTheme = false) {
    HomeScreen(HomeUiState.Content(), {}, {}, {}, {}, {})
}
