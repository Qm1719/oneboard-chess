package com.phubv.oneboard.data.puzzle

/**
 * The two manifest fields the app needs (api.md §3.1). The rest of `manifest.json` is for people.
 * No JSON library is on the classpath, and both are top-level integers, so they are read with a
 * pattern; the unit test reads the shipped file to catch a change of format.
 */
data class PuzzleManifest(val version: Int, val count: Int) {
    companion object {
        private val VERSION = Regex("\"version\"\\s*:\\s*(\\d+)")
        private val COUNT = Regex("\"count\"\\s*:\\s*(\\d+)")

        /** Null when either field is missing. */
        fun parseOrNull(json: String): PuzzleManifest? {
            val version = VERSION.find(json)?.groupValues?.get(1)?.toIntOrNull() ?: return null
            val count = COUNT.find(json)?.groupValues?.get(1)?.toIntOrNull() ?: return null
            return PuzzleManifest(version, count)
        }
    }
}
