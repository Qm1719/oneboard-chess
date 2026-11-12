package com.phubv.oneboard.domain.usecase.game

import com.phubv.oneboard.domain.model.Game
import com.phubv.oneboard.domain.repo.GameRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** The unfinished game for the Resume card on Home (AC-01); emits again on every change. */
class ObserveUnfinishedGameUseCase @Inject constructor(
    private val games: GameRepository,
) {
    operator fun invoke(): Flow<Game?> = games.observeUnfinished()
}
