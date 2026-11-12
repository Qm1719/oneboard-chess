package com.phubv.oneboard.data.player

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Times a radio station that has to start or that stalls (AC-39, NFR-N1): when the player waits for
 * data for [timeoutMs] in a row, [onTimeout] runs once. Any change that ends the wait (data arrives,
 * pause, stop, another item) restarts the count. It holds no player; the controller feeds it.
 */
internal class LiveStreamWatchdog(
    private val scope: CoroutineScope,
    private val timeoutMs: Long,
    private val onTimeout: () -> Unit,
) {
    private var job: Job? = null
    private var key: String? = null

    /**
     * @param waiting true while a station is wanted and the player buffers.
     * @param itemKey identifies the station; a new key starts a new count.
     */
    fun update(waiting: Boolean, itemKey: String?) {
        if (!waiting) {
            cancel()
            return
        }
        if (job?.isActive == true && key == itemKey) return
        cancel()
        key = itemKey
        job = scope.launch {
            delay(timeoutMs)
            job = null
            key = null
            onTimeout()
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        key = null
    }
}
