package com.phubv.oneboard.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phubv.oneboard.domain.usecase.game.ObserveUnfinishedGameUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** Home only reads state; every tap is navigation, handled by the nav graph. */
@HiltViewModel
class HomeViewModel @Inject constructor(
    observeUnfinishedGame: ObserveUnfinishedGameUseCase,
) : ViewModel() {

    val uiState: StateFlow<HomeUiState> = observeUnfinishedGame()
        .map<_, HomeUiState> { game -> HomeUiState.Content(resume = game) }
        // A failed read shows the tiles without the card (screens.md S01).
        .catch { emit(HomeUiState.Content(resume = null)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState.Loading)
}
