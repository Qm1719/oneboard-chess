package com.phubv.oneboard.data.sfx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * architecture.md §8.3, AC-25: move sounds never take audio focus. `requestAudioFocus` and
 * `AudioFocusRequest` may appear only under `data/player`, and never under `data/sfx`.
 */
class AudioFocusSourceScanTest {

    private val sourceRoot: File = run {
        var dir = File("").absoluteFile
        while (!dir.resolve("settings.gradle.kts").isFile) {
            dir = checkNotNull(dir.parentFile) { "settings.gradle.kts not found" }
        }
        dir.resolve("app/src/main/java/com/phubv/oneboard")
    }

    private fun hits(): List<String> = sourceRoot.walkTopDown()
        .filter { it.isFile && it.extension in setOf("kt", "java") }
        .filter { file -> TOKENS.any { it in file.readText() } }
        .map { it.relativeTo(sourceRoot).invariantSeparatorsPath }
        .toList()

    @Test
    fun soundEffectsSourcesExist() {
        assertTrue(sourceRoot.resolve("data/sfx").listFiles().orEmpty().any { it.extension == "kt" })
    }

    @Test
    fun noFocusRequestOutsideDataPlayer() { // AC-25
        assertEquals(emptyList<String>(), hits().filterNot { it.startsWith("data/player/") })
    }

    @Test
    fun noFocusRequestUnderDataSfx() { // AC-25
        assertEquals(emptyList<String>(), hits().filter { it.startsWith("data/sfx/") })
    }

    private companion object {
        val TOKENS = listOf("requestAudioFocus", "AudioFocusRequest")
    }
}
