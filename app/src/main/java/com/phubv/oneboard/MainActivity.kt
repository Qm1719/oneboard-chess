package com.phubv.oneboard

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.phubv.oneboard.ui.nav.OneBoardNavHost
import com.phubv.oneboard.ui.theme.OneBoardTheme
import dagger.hilt.android.AndroidEntryPoint

/** Single activity: theme and the nav graph (T08). */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            OneBoardTheme {
                OneBoardNavHost()
            }
        }
    }
}
