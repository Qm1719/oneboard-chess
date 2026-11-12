package com.phubv.oneboard.data.library

import com.phubv.oneboard.domain.model.TrackOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/**
 * AC-20: the audio files in `app/src/main/assets/music`, `tracks.json` and the allowed licences
 * agree. Reads the shipped files from the source tree (the unit test working directory is `app/`).
 */
class BundledTracksManifestTest {

    private val dir: File = listOf(File("src/main/assets/music"), File("app/src/main/assets/music")).first { it.isDirectory }
    private val rawManifest = File(dir, "tracks.json").readText()
    private val entries = TracksManifestParser.parse(rawManifest)

    private val audio = dir.listFiles().orEmpty().filter { it.extension.lowercase() in AUDIO_EXTENSIONS }

    private fun sha256(file: File): String =
        MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }

    @Test
    fun atLeastThreeIncludedTracks() {
        assertTrue("found ${entries.size} entries", entries.size >= 3)
    }

    @Test
    fun everyJsonEntryIsReadByTheParser() {
        // A malformed entry would be skipped by the parser; the number of "file" keys must match.
        assertEquals(Regex("\"file\"\\s*:").findAll(rawManifest).count(), entries.size)
    }

    @Test
    fun everyAudioAssetHasAManifestEntryAndEveryEntryHasAFile() {
        assertEquals(entries.map { it.file }.sorted(), audio.map { it.name }.sorted())
        assertEquals("a file is listed twice", entries.size, entries.map { it.file }.toSet().size)
    }

    @Test
    fun theFolderHoldsNothingElseButTheManifestAndTheLicences() {
        val others = dir.listFiles().orEmpty().map { it.name }.filter { n -> audio.none { it.name == n } } - setOf("tracks.json", "LICENSES.md")
        assertEquals("stray files would ship in the APK: $others", emptyList<String>(), others)
    }

    @Test
    fun everyLicenceIsAllowed() {
        for (e in entries) assertTrue("${e.file}: ${e.license}", e.license in ALLOWED_LICENCES)
    }

    @Test
    fun theLicenceLinkMatchesTheLicenceId() {
        for (e in entries) {
            val expected = when (e.license) {
                "CC-BY-4.0" -> "https://creativecommons.org/licenses/by/4.0/"
                "CC0-1.0" -> "https://creativecommons.org/publicdomain/zero/1.0/"
                else -> error("unexpected licence ${e.license}")
            }
            assertEquals(e.file, expected, e.licenseUrl)
        }
    }

    @Test
    fun everyEntryHasTheCreditsTheScreenShows() {
        for (e in entries) {
            assertTrue("${e.file}: artist", !e.artist.isNullOrBlank())
            assertTrue("${e.file}: source", e.sourceUrl?.startsWith("https://") == true)
            assertTrue("${e.file}: credit", !e.credit.isNullOrBlank())
            assertTrue("${e.file}: duration", e.durationMs > 0)
        }
    }

    @Test
    fun theSha256InTheManifestMatchesTheFile() {
        for (e in entries) assertEquals(e.file, e.sha256, sha256(File(dir, e.file)))
    }

    @Test
    fun totalAudioIsAtMostFifteenMegabytes() {
        val total = audio.sumOf { it.length() }
        assertTrue("total $total bytes", total <= 15_000_000)
    }

    @Test
    fun theFilesAreMp3() {
        for (f in audio) {
            val head = f.inputStream().use { it.readNBytes(3) }
            val id3 = head.contentEquals("ID3".toByteArray())
            val frameSync = head.size == 3 && head[0] == 0xFF.toByte() && (head[1].toInt() and 0xE0) == 0xE0
            assertTrue("${f.name} does not start like an MP3", id3 || frameSync)
        }
    }

    @Test
    fun licensesMdExistsAndNamesEveryFile() {
        val text = File(dir, "LICENSES.md").readText()
        for (e in entries) assertTrue("${e.file} missing from LICENSES.md", e.file in text)
    }

    @Test
    fun theSourceBuildsPlayableTracksFromTheShippedManifest() {
        val tracks = AssetBundledTrackSource { rawManifest }.tracks()

        assertEquals(entries.size, tracks.size)
        assertEquals(tracks.size, tracks.map { it.id }.toSet().size)
        for ((track, entry) in tracks.zip(entries)) {
            assertTrue(track.id < 0)
            assertEquals("asset:///music/${entry.file}", track.uri)
            assertEquals(TrackOrigin.BUNDLED, track.origin)
            assertEquals(entry.title, track.title)
        }
    }

    private companion object {
        val AUDIO_EXTENSIONS = setOf("mp3", "ogg", "oga", "wav", "flac", "m4a", "aac", "opus", "wma")
        val ALLOWED_LICENCES = setOf("CC0-1.0", "CC-BY-4.0")
    }
}
