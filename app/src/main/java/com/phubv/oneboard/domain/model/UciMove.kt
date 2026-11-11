package com.phubv.oneboard.domain.model

/**
 * A move in UCI notation: from-square + to-square + optional promotion letter, e.g. "e2e4", "e7e8q".
 * Only the syntax is checked here; legality is the engine's job (architecture.md §5).
 */
@JvmInline
value class UciMove(val value: String) {
    init {
        require(PATTERN.matches(value)) { "not a UCI move: $value" }
    }

    val from: Square get() = Square.fromName(value.substring(0, 2))!!
    val to: Square get() = Square.fromName(value.substring(2, 4))!!
    val promotion: PieceType? get() = value.getOrNull(4)?.let(PieceType::fromLetter)

    override fun toString(): String = value

    companion object {
        private val PATTERN = Regex("[a-h][1-8][a-h][1-8][nbrq]?")

        fun parseOrNull(value: String): UciMove? = if (PATTERN.matches(value)) UciMove(value) else null
    }
}
