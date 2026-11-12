package com.phubv.oneboard.data.puzzle

import android.content.Context
import java.io.InputStream

/** Where the shipped puzzle set comes from. Tests use an in-memory one. */
interface PuzzleSource {
    /** Opens `puzzles_v1.csv`; the caller closes the stream. */
    fun openCsv(): InputStream

    /** The text of `manifest.json`. */
    fun readManifest(): String
}

/** The files in `assets/puzzles/` (architecture.md §7.2). */
class AssetPuzzleSource(private val context: Context) : PuzzleSource {
    override fun openCsv(): InputStream = context.assets.open("$DIR/puzzles_v1.csv")

    override fun readManifest(): String =
        context.assets.open("$DIR/manifest.json").bufferedReader().use { it.readText() }

    private companion object {
        const val DIR = "puzzles"
    }
}
