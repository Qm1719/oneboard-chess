package com.phubv.oneboard.data.puzzle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PuzzleManifestTest {
    @Test
    fun readsVersionAndCount() {
        assertEquals(PuzzleManifest(2, 4000), PuzzleManifest.parseOrNull(manifestJson(version = 2, count = 4000)))
    }

    @Test
    fun missingFieldIsNull() {
        assertNull(PuzzleManifest.parseOrNull("""{ "version": 1 }"""))
        assertNull(PuzzleManifest.parseOrNull("""{ "count": 5 }"""))
        assertNull(PuzzleManifest.parseOrNull(""))
    }

    @Test
    fun theShippedManifestIsReadable() {
        val manifest = PuzzleManifest.parseOrNull(shippedAsset("manifest.json").readText())
        assertEquals(1, manifest?.version)
        assertEquals(true, (manifest?.count ?: 0) > 0)
    }
}
