package com.phubv.oneboard.domain.model

enum class StrongEval { NOT_PREPARED, PREPARING, READY, UNAVAILABLE }

/**
 * What the engine can do right now (api.md §4, AC-37).
 *
 * @property failure why [strongEval] is UNAVAILABLE: [AppError.NotEnoughStorage] or
 *   [AppError.StrongEvalUnavailable]; null in the other states. S02 shows the matching line.
 * @property progress share of the network copy done (0–1) while PREPARING; null when nothing is
 *   copied (the files are already in place) or in the other states.
 */
data class EngineCapabilities(
    val strongEval: StrongEval,
    val failure: AppError? = null,
    val progress: Float? = null,
)
