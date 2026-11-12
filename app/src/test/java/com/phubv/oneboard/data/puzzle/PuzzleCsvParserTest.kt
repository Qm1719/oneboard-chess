package com.phubv.oneboard.data.puzzle

import com.phubv.oneboard.data.puzzle.PuzzleCsvParser.Output
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// AC-12: the importer's parser (api.md §3.1 parser rules).
class PuzzleCsvParserTest {
    private val parser = PuzzleCsvParser()
    private val header = "PuzzleId,FEN,Moves,Rating,RatingDeviation,Popularity,NbPlays,Themes,GameUrl,OpeningTags"
    private val fen = "q3k1nr/1pp1nQpp/3p4/1P2p3/4P3/B1PP1b2/B5PP/5K2 b k - 0 17"
    private fun row(
        id: String = "00sHx",
        fen: String = this.fen,
        moves: String = "e8d7 a2e6 d7d8 f7f8",
        rating: String = "1760",
    ) = "$id,$fen,$moves,$rating,80,83,72,mate mateIn2 short,https://lichess.org/yyznGmXs/black#34,Italian_Game"

    private fun parse(vararg lines: String) = parser.parse(lines.asSequence()) as Output.Parsed

    @Test
    fun fixtureOfTwentyRowsParsesCompletely() {
        val result = parser.parse(fixtureCsv().lineSequence()) as Output.Parsed
        assertEquals(20, result.puzzles.size)
        assertEquals(0, result.skipped)
        assertEquals(20, result.dataRows)
        assertFalse(result.tooManySkipped)
        assertEquals(20, result.puzzles.map { it.puzzleId }.toSet().size)
    }

    @Test
    fun allColumnsAreReadByHeaderName() {
        val p = parse(header, row()).puzzles.single()
        assertEquals("00sHx", p.puzzleId)
        assertEquals(fen, p.fen)
        assertEquals("e8d7 a2e6 d7d8 f7f8", p.moves)
        assertEquals(1760, p.rating)
        assertEquals(80, p.ratingDeviation)
        assertEquals(83, p.popularity)
        assertEquals(72, p.nbPlays)
        assertEquals("mate mateIn2 short", p.themes)
        assertEquals("https://lichess.org/yyznGmXs/black#34", p.gameUrl)
        assertEquals("Italian_Game", p.openingTags)
    }

    @Test
    fun reorderedAndExtraColumnsAreFine() {
        val h = "DailyDate,Rating,Moves,FEN,PuzzleId"
        val r = ",1500,e8d7 a2e6,$fen,abc12"
        val p = parse(h, r).puzzles.single()
        assertEquals("abc12", p.puzzleId)
        assertEquals(1500, p.rating)
        assertEquals("", p.themes)
        assertNull(p.gameUrl)
        assertEquals(0, p.nbPlays)
    }

    @Test
    fun emptyOptionalFieldsBecomeNull() {
        val r = "x1,$fen,e8d7 a2e6,1500,80,83,72,fork,,"
        val p = parse(header, r).puzzles.single()
        assertNull(p.gameUrl)
        assertNull(p.openingTags)
    }

    @Test
    fun windowsLineEndingsBomAndBlankLinesAreIgnored() {
        val result = parser.parse(sequenceOf("${Char(0xFEFF)}$header\r", "", row() + "\r", "   ")) as Output.Parsed
        assertEquals(1, result.puzzles.size)
        assertEquals(1, result.dataRows)
        assertEquals(0, result.skipped)
    }

    @Test
    fun rowsBreakingARuleAreSkippedAndCounted() {
        val result = parse(
            header,
            row(id = "good1"),
            row(id = ""),                              // missing id
            row(id = "badfen", fen = "8/8/8 w - - 0"),   // five fields
            row(id = "odd", moves = "e8d7 a2e6 d7d8"),  // odd move count
            row(id = "none", moves = ""),               // zero moves
            row(id = "notuci", moves = "e8d7 zz"),     // not a UCI move
            row(id = "norating", rating = "n/a"),       // non-numeric rating
            row(id = "good1"),                          // repeated id
            "short,row",                                // too few fields
        )
        assertEquals(listOf("good1"), result.puzzles.map { it.puzzleId })
        assertEquals(8, result.skipped)
        assertEquals(9, result.dataRows)
        assertTrue(result.tooManySkipped)
    }

    @Test
    fun promotionMovesAreAccepted() {
        val p = parse(header, row(moves = "a7a8q b1c2")).puzzles.single()
        assertEquals("a7a8q b1c2", p.moves)
    }

    @Test
    fun oneSkippedRowInAHundredIsTolerated() {
        val good = (1..99).map { row(id = "p$it") }
        val ok = parse(header, *(good + row(id = "")).toTypedArray())
        assertEquals(1, ok.skipped)
        assertFalse(ok.tooManySkipped)

        val bad = parse(header, *(good.drop(1) + row(id = "") + row(id = "")).toTypedArray())
        assertEquals(2, bad.skipped)
        assertTrue(bad.tooManySkipped)
    }

    @Test
    fun aFileWithoutDataRowsIsNotTrusted() {
        assertTrue(parse(header).tooManySkipped)
    }

    @Test
    fun missingRequiredColumnOrNoHeaderIsABadHeader() {
        assertEquals(Output.BadHeader, parser.parse(sequenceOf("PuzzleId,FEN,Moves", "a,b,c")))
        assertEquals(Output.BadHeader, parser.parse(emptySequence()))
    }
}
