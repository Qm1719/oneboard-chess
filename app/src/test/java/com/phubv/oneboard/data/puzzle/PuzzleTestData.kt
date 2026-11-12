package com.phubv.oneboard.data.puzzle

import java.io.File
import java.io.IOException
import java.io.InputStream

/** A parsed row with placeholder FEN and moves; the data tests care about id, rating and themes only. */
fun puzzleEntity(id: String, rating: Int = 1200, themes: String = "fork") = PuzzleEntity(
    puzzleId = id,
    fen = "4k3/8/8/8/8/8/4P3/4K3 b - - 0 1",
    moves = "e8d8 e2e4",
    rating = rating,
    ratingDeviation = 75,
    popularity = 95,
    nbPlays = 2000,
    themes = themes,
    gameUrl = null,
    openingTags = null,
)

fun attemptEntity(
    puzzleId: String,
    outcome: String,
    startedAt: Long,
    finishedAt: Long? = startedAt + 10,
) = PuzzleAttemptEntity(
    puzzleId = puzzleId,
    startedAt = startedAt,
    finishedAt = finishedAt,
    outcome = outcome,
    ratingBefore = 1200,
    ratingAfter = 1210,
)

/** The 20-row sample taken from the shipped file (every 199th row). */
fun fixtureCsv(): String =
    checkNotNull(PuzzleSourceFixtures::class.java.classLoader.getResourceAsStream("puzzle_import_fixture.csv")) {
        "puzzle_import_fixture.csv is missing from test resources"
    }.bufferedReader().use { it.readText() }

object PuzzleSourceFixtures

/** The files that ship in the APK, read from the source tree (the unit test working directory is `app/`). */
fun shippedAsset(name: String): File =
    listOf(File("src/main/assets/puzzles/$name"), File("app/src/main/assets/puzzles/$name")).first { it.exists() }

/** In-memory [PuzzleSource] that counts how often the CSV is opened. */
class FakePuzzleSource(
    var csv: String = fixtureCsv(),
    var manifest: String = manifestJson(version = 1, count = 20),
) : PuzzleSource {
    var csvOpens = 0
        private set

    /** Makes the next [openCsv] throw once, as a failing asset read would. */
    var failNextOpen = false

    override fun openCsv(): InputStream {
        csvOpens++
        if (failNextOpen) {
            failNextOpen = false
            throw IOException("asset unreadable")
        }
        return csv.byteInputStream()
    }

    override fun readManifest(): String = manifest
}

fun manifestJson(version: Int, count: Int) =
    """{ "version": $version, "source": "x", "count": $count, "bands": { "400": 1 } }"""
