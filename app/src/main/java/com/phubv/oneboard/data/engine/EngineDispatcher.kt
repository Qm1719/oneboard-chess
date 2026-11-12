package com.phubv.oneboard.data.engine

import android.os.Process
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The one engine thread (architecture.md §6): a single-thread executor at
 * THREAD_PRIORITY_BACKGROUND, so searches run one at a time and stay below the audio threads.
 */
@Singleton
class EngineDispatcher @Inject constructor() {
    val dispatcher: CoroutineDispatcher = Executors.newSingleThreadExecutor { task ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            task.run()
        }, THREAD_NAME).apply { isDaemon = true }
    }.asCoroutineDispatcher()

    private companion object {
        const val THREAD_NAME = "oneboard-engine"
    }
}
