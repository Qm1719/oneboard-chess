package com.phubv.oneboard.data.puzzle

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/**
 * In-memory [PuzzleDao] that mirrors the SQL of the real one (like `FakeGameDao`). The SQL itself is
 * checked by Room's compiler at build time; this mirrors its meaning for the unit tests.
 */
class FakePuzzleDao : PuzzleDao() {
    val puzzles = MutableStateFlow<List<PuzzleEntity>>(emptyList())
    val themes = MutableStateFlow<List<PuzzleThemeEntity>>(emptyList())
    val attempts = MutableStateFlow<List<PuzzleAttemptEntity>>(emptyList())
    val profile = MutableStateFlow<PuzzleProfileEntity?>(null)

    /** Thrown by every call while set. */
    var failWith: Exception? = null

    /** Thrown by [insertThemes] only: simulates a failure half-way through the import transaction. */
    var failOnInsertThemes: Exception? = null

    private var nextAttemptId = 1L

    private fun check() {
        failWith?.let { throw it }
    }

    override suspend fun puzzleCount(): Int {
        check()
        return puzzles.value.size
    }

    override suspend fun themeCount(theme: String): Int {
        check()
        return themes.value.count { it.theme == theme }
    }

    override suspend fun getPuzzle(id: String): PuzzleEntity? {
        check()
        return puzzles.value.firstOrNull { it.puzzleId == id }
    }

    override suspend fun deleteAllPuzzles() {
        check()
        puzzles.value = emptyList()
    }

    override suspend fun deleteAllThemes() {
        check()
        themes.value = emptyList()
    }

    override suspend fun insertPuzzles(puzzles: List<PuzzleEntity>) {
        check()
        val ids = puzzles.map { it.puzzleId }.toSet()
        this.puzzles.value = this.puzzles.value.filter { it.puzzleId !in ids } + puzzles
    }

    override suspend fun insertThemes(themes: List<PuzzleThemeEntity>) {
        check()
        failOnInsertThemes?.let { throw it }
        this.themes.value = (this.themes.value + themes).distinct()
    }

    override suspend fun candidateIds(theme: String?, minRating: Int, maxRating: Int, recentLimit: Int): List<String> {
        check()
        val solved = attempts.value.filter { it.outcome != "ABANDONED" }.map { it.puzzleId }.toSet()
        val recent = attempts.value.sortedByDescending { it.startedAt }.take(recentLimit).map { it.puzzleId }.toSet()
        val withTheme = theme?.let { t -> themes.value.filter { it.theme == t }.map { it.puzzleId }.toSet() }
        return puzzles.value
            .filter { it.rating in minRating..maxRating }
            .filter { withTheme == null || it.puzzleId in withTheme }
            .filter { it.puzzleId !in solved && it.puzzleId !in recent }
            .map { it.puzzleId }
            .sorted()
    }

    override suspend fun leastRecentlySolvedId(theme: String?): String? {
        check()
        val withTheme = theme?.let { t -> themes.value.filter { it.theme == t }.map { it.puzzleId }.toSet() }
        return attempts.value
            .filter { it.outcome != "ABANDONED" }
            .filter { withTheme == null || it.puzzleId in withTheme }
            .groupBy { it.puzzleId }
            .map { (id, rows) -> id to rows.maxOf { it.finishedAt ?: it.startedAt } }
            .minWithOrNull(compareBy({ it.second }, { it.first }))
            ?.first
    }

    override suspend fun insertAttempt(attempt: PuzzleAttemptEntity): Long {
        check()
        val id = nextAttemptId++
        attempts.value = attempts.value + attempt.copy(id = id)
        return id
    }

    override suspend fun updateAttempt(attempt: PuzzleAttemptEntity): Int {
        check()
        var changed = 0
        attempts.value = attempts.value.map {
            if (it.id == attempt.id) {
                changed++
                attempt
            } else {
                it
            }
        }
        return changed
    }

    override fun observeAttemptStats(): Flow<AttemptStatsRow> = attempts.map { rows ->
        failWith?.let { throw it }
        AttemptStatsRow(
            attempts = rows.size,
            puzzlesSolved = rows.filter { it.outcome != "ABANDONED" }.map { it.puzzleId }.toSet().size,
            firstTrySolved = rows.count { it.outcome == "SOLVED_FIRST_TRY" },
        )
    }

    override fun observeProfile(): Flow<PuzzleProfileEntity?> = profile.map {
        failWith?.let { e -> throw e }
        it
    }

    override suspend fun getProfile(): PuzzleProfileEntity? {
        check()
        return profile.value
    }

    override suspend fun insertProfileIfAbsent(profile: PuzzleProfileEntity): Long {
        check()
        if (this.profile.value != null) return -1
        this.profile.value = profile
        return 0
    }

    override suspend fun setPuzzleSetVersion(version: Int): Int {
        check()
        return update { it.copy(puzzleSetVersion = version) }
    }

    override suspend fun updateThemeFilter(theme: String?): Int {
        check()
        return update { it.copy(themeFilter = theme) }
    }

    override suspend fun updateProfile(
        rating: Int,
        ratedAttempts: Int,
        streak: Int,
        bestStreak: Int,
        themeFilter: String?,
    ): Int {
        check()
        return update {
            it.copy(
                rating = rating,
                ratedAttempts = ratedAttempts,
                streak = streak,
                bestStreak = bestStreak,
                themeFilter = themeFilter,
            )
        }
    }

    private fun update(change: (PuzzleProfileEntity) -> PuzzleProfileEntity): Int {
        val current = profile.value ?: return 0
        profile.value = change(current)
        return 1
    }
}
