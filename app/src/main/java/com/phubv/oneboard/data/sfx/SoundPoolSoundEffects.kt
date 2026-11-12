package com.phubv.oneboard.data.sfx

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.phubv.oneboard.R
import com.phubv.oneboard.domain.repo.Sfx
import com.phubv.oneboard.domain.repo.SoundEffects
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * architecture.md §8.3: a [SoundPool] with `USAGE_GAME` / `CONTENT_TYPE_SONIFICATION`. It makes no
 * focus request, so the system mixes the effects over our music or another app's and nothing pauses
 * or ducks. `USAGE_GAME` plays on the media stream, so the volume keys set music and effects together.
 *
 * The six samples are loaded when this singleton is created; one asked for before it is loaded is skipped.
 */
@Singleton
class SoundPoolSoundEffects @Inject constructor(
    @ApplicationContext context: Context,
) : SoundEffects {

    private val pool: SoundPool = SoundPool.Builder()
        .setMaxStreams(MAX_STREAMS)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()

    /** Sample id → effect, filled at load time. */
    private val pending = ConcurrentHashMap<Int, Sfx>()

    /** Effect → sample id, only once the sample has loaded. */
    private val loaded = ConcurrentHashMap<Sfx, Int>()

    init {
        pool.setOnLoadCompleteListener { _, sampleId, status ->
            val sfx = pending.remove(sampleId)
            if (sfx != null && status == LOAD_OK) loaded[sfx] = sampleId
        }
        RESOURCES.forEach { (sfx, res) -> pending[pool.load(context, res, 1)] = sfx }
    }

    override fun play(sfx: Sfx) {
        val sampleId = loaded[sfx] ?: return
        pool.play(sampleId, VOLUME, VOLUME, 1, 0, 1f)
    }

    private companion object {
        const val MAX_STREAMS = 2
        const val VOLUME = 0.7f
        const val LOAD_OK = 0

        val RESOURCES = mapOf(
            Sfx.MOVE to R.raw.sfx_move,
            Sfx.CAPTURE to R.raw.sfx_capture,
            Sfx.CHECK to R.raw.sfx_check,
            Sfx.GAME_END to R.raw.sfx_game_end,
            Sfx.PUZZLE_CORRECT to R.raw.sfx_puzzle_correct,
            Sfx.PUZZLE_WRONG to R.raw.sfx_puzzle_wrong,
        )
    }
}
