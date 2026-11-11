package com.phubv.oneboard.domain.model

/** Engine level 1..8 (api.md §2.3). Levels 7 and 8 need the strong (NNUE) evaluation. */
data class EngineLevel(val level: Int) {
    init {
        require(level in MIN..MAX) { "engine level out of range: $level" }
    }

    val needsStrongEval: Boolean get() = level >= 7

    companion object {
        const val MIN = 1
        const val MAX = 8
    }
}
