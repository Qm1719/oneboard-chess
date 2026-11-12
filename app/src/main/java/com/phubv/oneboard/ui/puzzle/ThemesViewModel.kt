package com.phubv.oneboard.ui.puzzle

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phubv.oneboard.domain.model.PuzzleStats
import com.phubv.oneboard.domain.model.getOrNull
import com.phubv.oneboard.domain.usecase.puzzle.CountPuzzlesUseCase
import com.phubv.oneboard.domain.usecase.puzzle.ObservePuzzleProfileUseCase
import com.phubv.oneboard.domain.usecase.puzzle.ObservePuzzleStatsUseCase
import com.phubv.oneboard.domain.usecase.puzzle.PuzzleThemes
import com.phubv.oneboard.domain.usecase.puzzle.SetPuzzleThemeUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One row of the theme list: the Lichess [key] and how many puzzles have it (AC-18). */
data class ThemeCount(val key: String, val count: Int)

/** S07 states (api.md §6). Empty stats is [Content] with `stats.hasAttempts == false`: the theme list still shows. */
sealed interface ThemesUiState {
    data object Loading : ThemesUiState

    /**
     * @property allCount puzzles in the whole set, shown on the "All themes" row.
     * @property selected the stored theme filter; null means "All themes" is checked.
     */
    data class Content(
        val allCount: Int,
        val themes: List<ThemeCount>,
        val selected: String?,
        val stats: PuzzleStats,
    ) : ThemesUiState
}

/** S07 (AC-18, AC-19). The choice is stored at once, so it survives a restart. */
@HiltViewModel
class ThemesViewModel @Inject constructor(
    private val countPuzzles: CountPuzzlesUseCase,
    private val setTheme: SetPuzzleThemeUseCase,
    observeProfile: ObservePuzzleProfileUseCase,
    observeStats: ObservePuzzleStatsUseCase,
) : ViewModel() {

    private class Counts(val all: Int, val themes: List<ThemeCount>)

    private val counts = MutableStateFlow<Counts?>(null)

    val uiState: StateFlow<ThemesUiState> = combine(
        counts,
        observeProfile(),
        observeStats(),
    ) { counts, profile, stats ->
        if (counts == null) {
            ThemesUiState.Loading
        } else {
            ThemesUiState.Content(counts.all, counts.themes, profile.themeFilter, stats)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ThemesUiState.Loading)

    init {
        viewModelScope.launch {
            // A count that cannot be read shows as 0; the rows still work.
            val all = countPuzzles(null).getOrNull() ?: 0
            val rows = PuzzleThemes.keys.map { ThemeCount(it, countPuzzles(it).getOrNull() ?: 0) }
            counts.value = Counts(all, rows)
        }
    }

    /** [theme] null removes the filter ("All themes"). */
    fun choose(theme: String?) {
        viewModelScope.launch { setTheme(theme) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
