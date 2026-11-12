package com.phubv.oneboard.domain.usecase.puzzle

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.PuzzleProfile
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.repo.PuzzleRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** The 15 themes the app offers (architecture.md §7.4, Lichess keys). Other stored keys are ignored by the filter. */
object PuzzleThemes {
    val keys: List<String> = listOf(
        "mateIn1", "mateIn2", "mateIn3", "fork", "pin", "skewer", "discoveredAttack", "doubleCheck",
        "sacrifice", "deflection", "hangingPiece", "trappedPiece", "backRankMate", "promotion", "endgame",
    )
}

/** The stored profile: rating for S06's info row and the theme filter for S06 and S07 (AC-18). Emits on every change. */
class ObservePuzzleProfileUseCase @Inject constructor(private val repository: PuzzleRepository) {
    operator fun invoke(): Flow<PuzzleProfile> = repository.observeProfile()
}

/** AC-18: how many puzzles a theme has; `null` counts all of them. */
class CountPuzzlesUseCase @Inject constructor(private val repository: PuzzleRepository) {
    suspend operator fun invoke(theme: String?): Result<Int, AppError> = repository.count(theme)
}

/** AC-18: stores the theme filter (`null` = all themes) so it survives a restart. */
class SetPuzzleThemeUseCase @Inject constructor(private val repository: PuzzleRepository) {
    suspend operator fun invoke(theme: String?): Result<Unit, AppError> = repository.setThemeFilter(theme)
}
