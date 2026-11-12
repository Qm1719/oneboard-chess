package com.phubv.oneboard.domain.repo

/** The six short effects of FR-23 (api.md §3.4). */
enum class Sfx { MOVE, CAPTURE, CHECK, GAME_END, PUZZLE_CORRECT, PUZZLE_WRONG }

/**
 * Plays one short effect, mixed over any music: it never takes audio focus (architecture.md §8.3).
 * A sample that is not loaded yet is skipped, never queued. The "Move sounds" setting is checked by
 * the caller (`PlayMoveSoundUseCase`).
 */
interface SoundEffects {
    fun play(sfx: Sfx)
}
