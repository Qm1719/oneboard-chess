package com.phubv.oneboard.data.puzzle

import com.phubv.oneboard.domain.model.UciMove

/**
 * Reads the shipped puzzle CSV (api.md §3.1). Columns are found by header name, so extra or
 * reordered columns (Lichess added `DailyDate`) do no harm. No field in the shipped subset contains
 * a comma or a quote, so a plain split is correct (the build pipeline enforces it).
 */
class PuzzleCsvParser {
    private companion object {
        /** A UTF-8 file saved by some editors starts with U+FEFF; written as a code point because lint flags the literal. */
        val BYTE_ORDER_MARK = Char(0xFEFF)
    }

    sealed interface Output {
        /** The header lacks one of the required columns, or there is no header. */
        data object BadHeader : Output

        /**
         * @property skipped rows left out: missing id, a FEN without six fields, an odd or zero move
         *   count, a move that is not UCI, a non-numeric rating or a repeated id.
         * @property dataRows non-blank rows after the header, skipped ones included.
         */
        data class Parsed(val puzzles: List<PuzzleEntity>, val skipped: Int, val dataRows: Int) : Output {
            /** More than 1 % of the rows skipped (or no rows at all) means the file is not trusted. */
            val tooManySkipped: Boolean get() = dataRows == 0 || skipped * 100L > dataRows
        }
    }

    fun parse(lines: Sequence<String>): Output {
        val iterator = lines.map { it.trimEnd('\r') }.filter { it.isNotBlank() }.iterator()
        if (!iterator.hasNext()) return Output.BadHeader
        val header = iterator.next().trimStart(BYTE_ORDER_MARK).split(',').map { it.trim() }
        fun column(name: String) = header.indexOf(name)
        val id = column("PuzzleId")
        val fen = column("FEN")
        val moves = column("Moves")
        val rating = column("Rating")
        if (listOf(id, fen, moves, rating).any { it < 0 }) return Output.BadHeader
        val deviation = column("RatingDeviation")
        val popularity = column("Popularity")
        val plays = column("NbPlays")
        val themes = column("Themes")
        val gameUrl = column("GameUrl")
        val opening = column("OpeningTags")

        val seen = HashSet<String>()
        val puzzles = ArrayList<PuzzleEntity>()
        var skipped = 0
        var rows = 0
        while (iterator.hasNext()) {
            rows++
            val f = iterator.next().split(',')
            fun field(index: Int) = if (index < 0) "" else f.getOrNull(index)?.trim().orEmpty()

            val puzzleId = field(id)
            val moveList = field(moves).split(' ').filter { it.isNotEmpty() }
            val puzzleRating = field(rating).toIntOrNull()
            val valid = puzzleId.isNotEmpty() &&
                field(fen).split(' ').size == 6 &&
                moveList.isNotEmpty() && moveList.size % 2 == 0 &&
                moveList.all { UciMove.parseOrNull(it) != null } &&
                puzzleRating != null &&
                seen.add(puzzleId)
            if (!valid) {
                skipped++
                continue
            }
            puzzles += PuzzleEntity(
                puzzleId = puzzleId,
                fen = field(fen),
                moves = moveList.joinToString(" "),
                rating = puzzleRating!!,
                ratingDeviation = field(deviation).toIntOrNull() ?: 0,
                popularity = field(popularity).toIntOrNull() ?: 0,
                nbPlays = field(plays).toIntOrNull() ?: 0,
                themes = field(themes).split(' ').filter { it.isNotEmpty() }.distinct().joinToString(" "),
                gameUrl = field(gameUrl).ifEmpty { null },
                openingTags = field(opening).ifEmpty { null },
            )
        }
        return Output.Parsed(puzzles, skipped, rows)
    }
}
