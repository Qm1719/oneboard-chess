package com.phubv.oneboard.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.StrongEval
import com.phubv.oneboard.domain.model.Track
import com.phubv.oneboard.domain.usecase.music.ObserveLibraryUseCase
import com.phubv.oneboard.domain.usecase.settings.ObserveEngineInfoUseCase
import com.phubv.oneboard.domain.usecase.settings.RunEngineSelfTestUseCase
import com.phubv.oneboard.domain.usecase.settings.SelfTestResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface EngineVersion {
    data object Loading : EngineVersion
    data class Known(val text: String) : EngineVersion

    /** The native library could not be loaded or answered with an error (AC-29). */
    data object Unavailable : EngineVersion
}

/** States of the self-test button (screens.md S13). */
sealed interface SelfTestState {
    data object Idle : SelfTestState
    data object Running : SelfTestState
    data class Passed(val elapsedMs: Long) : SelfTestState
    data class Failed(val reason: String) : SelfTestState
}

/** @property musicCredits the included tracks, listed under "Music credits" (AC-20). */
data class AboutUiState(
    val engine: EngineVersion = EngineVersion.Loading,
    val strongEval: StrongEval = StrongEval.NOT_PREPARED,
    val selfTest: SelfTestState = SelfTestState.Idle,
    val musicCredits: List<Track> = emptyList(),
)

/** S13 (AC-20, AC-33, AC-38). The self-test runs off the main thread inside the engine layer. */
@HiltViewModel
class AboutViewModel @Inject constructor(
    private val engineInfo: ObserveEngineInfoUseCase,
    private val runSelfTest: RunEngineSelfTestUseCase,
    library: ObserveLibraryUseCase,
) : ViewModel() {

    private val _state = MutableStateFlow(
        AboutUiState(strongEval = engineInfo.capabilities.value.strongEval, musicCredits = library.bundled()),
    )
    val state: StateFlow<AboutUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            engineInfo.capabilities.collect { caps -> _state.update { it.copy(strongEval = caps.strongEval) } }
        }
        viewModelScope.launch {
            val version = when (val result = engineInfo.version()) {
                is Result.Ok -> EngineVersion.Known(result.value)
                is Result.Err -> EngineVersion.Unavailable
            }
            _state.update { it.copy(engine = version) }
        }
    }

    fun runSelfTest() {
        if (_state.value.selfTest == SelfTestState.Running) return
        _state.update { it.copy(selfTest = SelfTestState.Running) }
        viewModelScope.launch {
            val result = when (val r = runSelfTest.invoke()) {
                is SelfTestResult.Passed -> SelfTestState.Passed(r.elapsedMs)
                is SelfTestResult.Failed -> SelfTestState.Failed(r.reason)
            }
            _state.update { it.copy(selfTest = result) }
        }
    }
}
