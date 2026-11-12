package com.phubv.oneboard.fakes

import com.phubv.oneboard.domain.repo.Sfx
import com.phubv.oneboard.domain.repo.SoundEffects

/** Records every effect asked for. */
class FakeSoundEffects : SoundEffects {
    val played = mutableListOf<Sfx>()

    override fun play(sfx: Sfx) {
        played += sfx
    }
}
