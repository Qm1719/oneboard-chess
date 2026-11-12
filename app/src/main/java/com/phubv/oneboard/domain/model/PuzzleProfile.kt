package com.phubv.oneboard.domain.model

/** The single puzzle profile of this device (api.md §4, §5). [themeFilter] null means all themes. */
data class PuzzleProfile(
    val rating: Int,
    val ratedAttempts: Int,
    val streak: Int,
    val bestStreak: Int,
    val themeFilter: String?,
) {
    companion object {
        /** AC-16: a new profile has rating 1200. */
        const val INITIAL_RATING = 1200

        val NEW = PuzzleProfile(
            rating = INITIAL_RATING,
            ratedAttempts = 0,
            streak = 0,
            bestStreak = 0,
            themeFilter = null,
        )
    }
}
