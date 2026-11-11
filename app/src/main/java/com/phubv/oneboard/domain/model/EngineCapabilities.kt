package com.phubv.oneboard.domain.model

enum class StrongEval { NOT_PREPARED, PREPARING, READY, UNAVAILABLE }

data class EngineCapabilities(val strongEval: StrongEval)
