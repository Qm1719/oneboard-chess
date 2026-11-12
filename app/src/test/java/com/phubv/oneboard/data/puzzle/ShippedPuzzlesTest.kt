package com.phubv.oneboard.data.puzzle

import com.phubv.oneboard.data.puzzle.PuzzleCsvParser.Output
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test

// AC-12: "the number of puzzles in the database equals the manifest count" for the file that ships.
class ShippedPuzzlesTest {
    @Test
    fun shippedCsvParsesWithoutSkippedRowsAndMatchesTheManifestCount() {
        val manifest = PuzzleManifest.parseOrNull(shippedAsset("manifest.json").readText())
        assertNotNull(manifest)
        val parsed = shippedAsset("puzzles_v1.csv").useLines { PuzzleCsvParser().parse(it) } as Output.Parsed
        assertEquals(0, parsed.skipped)
        assertFalse(parsed.tooManySkipped)
        assertEquals(manifest!!.count, parsed.puzzles.size)
    }

    @Test
    fun everyShippedRowHasAReadableMoveLine() {
        val parsed = shippedAsset("puzzles_v1.csv").useLines { PuzzleCsvParser().parse(it) } as Output.Parsed
        assertEquals(parsed.puzzles.size, parsed.puzzles.mapNotNull { it.toPuzzle() }.size)
    }
}
