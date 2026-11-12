package com.phubv.oneboard.data.library

import com.phubv.oneboard.domain.model.Track
import com.phubv.oneboard.domain.model.TrackOrigin

/** The tracks inside the APK (architecture.md §8.2). */
interface BundledTrackSource {
    fun tracks(): List<Track>
}

/** Used when no tracks are bundled; the Included tab then shows its empty state. */
object NoBundledTracks : BundledTrackSource {
    override fun tracks(): List<Track> = emptyList()
}

/** One entry of `assets/music/tracks.json`. */
data class BundledTrackEntry(
    val file: String,
    val title: String,
    val artist: String?,
    val durationMs: Long,
    /** Licence id such as `CC-BY-4.0` or `CC0-1.0`; the unit test limits it to the allowed ones. */
    val license: String,
    val licenseUrl: String?,
    val sourceUrl: String?,
    /** The attribution text the author asks for, shown on the credits screen. */
    val credit: String?,
    val sha256: String?,
)

/**
 * Reads `tracks.json`. No JSON library is on the classpath, so the file is read with patterns:
 * every `{ ... }` after `"tracks"` is one entry, and its fields are string or integer values. A
 * brace inside a value is not supported (the unit test reads the shipped file to catch that). An
 * entry without `file`, `title` or `license` is skipped.
 */
object TracksManifestParser {
    private val OBJECT = Regex("\\{[^{}]*\\}")
    private val NUMBER = Regex("\"durationMs\"\\s*:\\s*(\\d+)")

    fun parse(json: String): List<BundledTrackEntry> {
        val start = json.indexOf("\"tracks\"").takeIf { it >= 0 } ?: return emptyList()
        return OBJECT.findAll(json, start).mapNotNull { entry(it.value) }.toList()
    }

    private fun entry(text: String): BundledTrackEntry? {
        val file = string(text, "file") ?: return null
        val title = string(text, "title") ?: return null
        val license = string(text, "license") ?: return null
        return BundledTrackEntry(
            file = file,
            title = title,
            artist = string(text, "artist"),
            durationMs = NUMBER.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L,
            license = license,
            licenseUrl = string(text, "licenseUrl"),
            sourceUrl = string(text, "sourceUrl"),
            credit = string(text, "credit"),
            sha256 = string(text, "sha256"),
        )
    }

    /** The value of a string field, with JSON escapes resolved; null if the field is absent or empty. */
    private fun string(text: String, key: String): String? {
        val match = Regex("\"" + Regex.escape(key) + "\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(text) ?: return null
        return unescape(match.groupValues[1]).takeIf { it.isNotEmpty() }
    }

    private fun unescape(raw: String): String {
        if ('\\' !in raw) return raw
        val out = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c != '\\' || i + 1 >= raw.length) {
                out.append(c)
                i++
                continue
            }
            when (val next = raw[i + 1]) {
                'n' -> out.append('\n')
                't' -> out.append('\t')
                'r' -> out.append('\r')
                'b' -> out.append('\b')
                'f' -> out.append('\u000C')
                'u' -> {
                    val code = raw.substring(i + 2, minOf(i + 6, raw.length)).toIntOrNull(16)
                    if (code != null && i + 6 <= raw.length) {
                        out.append(code.toChar())
                        i += 4
                    } else {
                        out.append(next)
                    }
                }
                else -> out.append(next) // \" \\ \/
            }
            i += 2
        }
        return out.toString()
    }
}

/** Maps a manifest entry to a playable [Track]: negative id, `asset:///music/<file>` URI, origin BUNDLED. */
internal fun BundledTrackEntry.toTrack(index: Int): Track = Track(
    id = -(index + 1L),
    uri = "asset:///music/$file",
    title = title,
    artist = artist,
    album = null,
    durationMs = durationMs,
    origin = TrackOrigin.BUNDLED,
    creditLine = credit,
    licenseUrl = licenseUrl,
    pageUrl = sourceUrl,
)

/**
 * The included tracks, read once from `assets/music/tracks.json` (architecture.md §8.2). A missing
 * or unreadable file gives an empty list, never a crash. [readManifest] returns the file's text or
 * null; the Hilt module passes the asset reader.
 */
class AssetBundledTrackSource(private val readManifest: () -> String?) : BundledTrackSource {
    private val cached: List<Track> by lazy {
        val text = try {
            readManifest()
        } catch (e: java.io.IOException) {
            null
        }
        text?.let { TracksManifestParser.parse(it) }.orEmpty().mapIndexed { i, entry -> entry.toTrack(i) }
    }

    override fun tracks(): List<Track> = cached

    companion object {
        const val MANIFEST_PATH = "music/tracks.json"
    }
}
