package com.phubv.oneboard.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phubv.oneboard.domain.repo.Settings
import com.phubv.oneboard.domain.usecase.settings.ObserveSettingsUseCase
import com.phubv.oneboard.domain.usecase.settings.UpdateSettingUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * S12 (AC-11). Each change is written at once; the screen reads the stored value back from the same
 * flow, so what it shows is what is saved. The game screen reads [settings] too.
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    observeSettings: ObserveSettingsUseCase,
    private val update: UpdateSettingUseCase,
) : ViewModel() {

    val settings: StateFlow<Settings> = observeSettings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), Settings())

    fun setMoveSounds(enabled: Boolean) {
        viewModelScope.launch { update.moveSounds(enabled) }
    }

    fun setShowLegalMoves(enabled: Boolean) {
        viewModelScope.launch { update.showLegalMoves(enabled) }
    }

    fun setDefaultLevel(level: Int) {
        viewModelScope.launch { update.defaultLevel(level) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
