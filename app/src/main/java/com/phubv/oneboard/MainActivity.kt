package com.phubv.oneboard

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.phubv.oneboard.data.engine.EngineDebugCheck
import com.phubv.oneboard.data.engine.runEngineDebugCheck
import com.phubv.oneboard.ui.nav.OneBoardNavHost
import com.phubv.oneboard.ui.theme.OneBoardTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

/** Single activity: theme and the nav graph (T08). */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            OneBoardTheme {
                OneBoardNavHost(homeFooter = { if (BuildConfig.DEBUG) EngineDebugButton() })
            }
        }
    }
}

/** Temporary T05 check of the native bridge; removed when T21 adds the self-test. */
private sealed interface EngineDebugState {
    data object Idle : EngineDebugState
    data object Running : EngineDebugState
    data class Done(val check: EngineDebugCheck) : EngineDebugState
    data object Unavailable : EngineDebugState
}

@Composable
private fun EngineDebugButton() {
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<EngineDebugState>(EngineDebugState.Idle) }
    Button(
        enabled = state != EngineDebugState.Running,
        onClick = {
            state = EngineDebugState.Running
            scope.launch {
                state = runEngineDebugCheck()?.let { EngineDebugState.Done(it) }
                    ?: EngineDebugState.Unavailable
            }
        },
    ) {
        Text(text = stringResource(R.string.debug_engine_check))
    }
    when (val s = state) {
        EngineDebugState.Idle, EngineDebugState.Running -> Unit
        is EngineDebugState.Done -> Text(
            text = stringResource(R.string.debug_engine_result, s.check.version, s.check.perftStart3),
        )
        EngineDebugState.Unavailable -> Text(text = stringResource(R.string.debug_engine_unavailable))
    }
}
