package com.phubv.oneboard.data.library

import com.phubv.oneboard.domain.model.TrackOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

// AC-20
class TracksManifestParserTest {

    private val sample = """
        {
          "version": 1,
          "tracks": [
            {
              "file": "a.mp3", "title": "Café \"Zen\"", "artist": "Some Artist",
              "durationMs": 61000, "license": "CC-BY-4.0",
              "licenseUrl": "https://creativecommons.org/licenses/by/4.0/",
              "sourceUrl": "https://example.org/a", "credit": "Music: A \\ B", "sha256": "abc"
            },
            { "file": "b.mp3", "title": "Plain", "license": "CC0-1.0" },
            { "title": "No file", "license": "CC0-1.0" },
            { "file": "c.mp3", "title": "No licence" }
          ]
        }
    """.trimIndent()

    @Test
    fun readsEveryField_andResolvesJsonEscapes() {
        val a = TracksManifestParser.parse(sample).first()

        assertEquals("a.mp3", a.file)
        assertEquals("Café \"Zen\"", a.title)
        assertEquals("Some Artist", a.artist)
        assertEquals(61_000L, a.durationMs)
        assertEquals("CC-BY-4.0", a.license)
        assertEquals("https://creativecommons.org/licenses/by/4.0/", a.licenseUrl)
        assertEquals("https://example.org/a", a.sourceUrl)
        assertEquals("Music: A \\ B", a.credit)
        assertEquals("abc", a.sha256)
    }

    @Test
    fun optionalFieldsMayBeMissing_entriesWithoutFileTitleOrLicenceAreSkipped() {
        val entries = TracksManifestParser.parse(sample)

        assertEquals(listOf("a.mp3", "b.mp3"), entries.map { it.file })
        val b = entries[1]
        assertNull(b.artist)
        assertNull(b.credit)
        assertEquals(0L, b.durationMs)
    }

    @Test
    fun noTracksArray_orEmptyText_givesNothing() {
        assertTrue(TracksManifestParser.parse("").isEmpty())
        assertTrue(TracksManifestParser.parse("""{ "version": 1 }""").isEmpty())
        assertTrue(TracksManifestParser.parse("not json at all").isEmpty())
    }

    @Test
    fun theSourceNumbersTracksFromMinusOne_andPointsAtTheAsset() {
        val tracks = AssetBundledTrackSource { sample }.tracks()

        assertEquals(listOf(-1L, -2L), tracks.map { it.id })
        with(tracks.first()) {
            assertEquals("asset:///music/a.mp3", uri)
            assertEquals(TrackOrigin.BUNDLED, origin)
            assertEquals("Music: A \\ B", creditLine)
            assertEquals("https://creativecommons.org/licenses/by/4.0/", licenseUrl)
            assertEquals("https://example.org/a", pageUrl)
            assertEquals(61_000L, durationMs)
            assertNull(album)
        }
    }

    @Test
    fun missingOrUnreadableManifest_isAnEmptyList() {
        assertTrue(AssetBundledTrackSource { null }.tracks().isEmpty())
        assertTrue(AssetBundledTrackSource { throw IOException("no asset") }.tracks().isEmpty())
    }

    @Test
    fun theManifestIsReadOnce() {
        var reads = 0
        val source = AssetBundledTrackSource {
            reads++
            sample
        }
        source.tracks()
        source.tracks()
        assertEquals(1, reads)
    }
}
