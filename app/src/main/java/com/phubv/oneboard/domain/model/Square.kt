package com.phubv.oneboard.domain.model

/** A board square by index: a1 = 0, b1 = 1 … h8 = 63 (same order as `PositionSnapshot.board`). */
@JvmInline
value class Square(val index: Int) {
    init {
        require(index in 0..63) { "square index out of range: $index" }
    }

    /** 0 = file a … 7 = file h. */
    val file: Int get() = index % 8

    /** 0 = rank 1 … 7 = rank 8. */
    val rank: Int get() = index / 8

    val name: String get() = "${'a' + file}${'1' + rank}"

    override fun toString(): String = name

    companion object {
        /** Parses a square name such as "e4"; null if it is not one. */
        fun fromName(name: String): Square? {
            if (name.length != 2) return null
            val file = name[0] - 'a'
            val rank = name[1] - '1'
            if (file !in 0..7 || rank !in 0..7) return null
            return Square(rank * 8 + file)
        }
    }
}
