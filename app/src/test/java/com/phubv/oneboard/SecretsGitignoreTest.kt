package com.phubv.oneboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

/** AC-30: no secrets in the repository; local.properties stays out of git. */
class SecretsGitignoreTest {

    @Test
    fun localPropertiesIsGitignored() { // AC-30
        val rules = projectRoot().resolve(".gitignore").readLines()
            .map { it.substringBefore("#").trim() }
            .filter { it.isNotEmpty() }
        assertTrue(
            rules.any { it == "local.properties" || it == "/local.properties" },
        )
    }

    @Test
    fun trackedFilesContainNoKeyPatterns() { // AC-30
        val root = projectRoot()
        val hits = trackedFiles(root)
            .filter { it.isFile && it.length() <= MAX_SCAN_BYTES }
            .mapNotNull { file ->
                val bytes = file.readBytes()
                if (bytes.take(BINARY_PROBE).any { it == 0.toByte() }) return@mapNotNull null
                val found = findKeyPatterns(String(bytes, Charsets.UTF_8))
                if (found.isEmpty()) null else "${file.relativeTo(root)}: $found"
            }
        assertEquals("Key patterns found in tracked files", emptyList<String>(), hits)
    }

    @Test
    fun scannerDetectsEachPattern() { // AC-30
        val clientId = "JAMENDO_" + "CLIENT_" + "ID=abc123def"
        val googleKey = "AI" + "za" + "A".repeat(35)
        val pem = "-----BEGIN " + "RSA PRIVATE" + " KEY-----"
        assertEquals(1, findKeyPatterns(clientId).size)
        assertEquals(1, findKeyPatterns(googleKey).size)
        assertEquals(1, findKeyPatterns(pem).size)
    }

    @Test
    fun scannerIgnoresEmptyValuesAndProse() { // AC-30
        assertTrue(findKeyPatterns("JAMENDO_" + "CLIENT_" + "ID=").isEmpty())
        assertTrue(findKeyPatterns("The Jamendo `client_id` goes in local.properties").isEmpty())
        assertFalse(findKeyPatterns("client" + "_id = \"x9y8z7w6\"").isEmpty())
    }

    private fun findKeyPatterns(text: String): List<String> =
        KEY_PATTERNS.mapNotNull { (name, regex) -> if (regex.containsMatchIn(text)) name else null }

    /** Files git would commit (tracked plus untracked, minus ignored); tree walk without git. */
    private fun trackedFiles(root: File): List<File> =
        gitFiles(root) ?: root.walkTopDown()
            .onEnter { it.name !in SKIPPED_DIRS && it.relativeTo(root).path != "engine/target" }
            .filter { it.isFile && it.name != "local.properties" }
            .toList()

    private fun gitFiles(root: File): List<File>? = try {
        val process = ProcessBuilder(
            "git", "ls-files", "-z", "--cached", "--others", "--exclude-standard",
        ).directory(root).redirectErrorStream(false).start()
        val output = process.inputStream.bufferedReader().readText()
        val finished = process.waitFor(GIT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        if (finished && process.exitValue() == 0) {
            output.split('\u0000').filter { it.isNotEmpty() }.map { root.resolve(it) }
        } else {
            null
        }
    } catch (_: java.io.IOException) {
        null
    }

    private fun projectRoot(): File {
        var dir = File("").absoluteFile
        while (!dir.resolve("settings.gradle.kts").isFile) {
            dir = checkNotNull(dir.parentFile) { "settings.gradle.kts not found" }
        }
        return dir
    }

    private companion object {
        const val MAX_SCAN_BYTES = 2L * 1024 * 1024
        const val BINARY_PROBE = 8000
        const val GIT_TIMEOUT_SECONDS = 30L
        val SKIPPED_DIRS = setOf(".git", ".gradle", ".kotlin", ".idea", "build")

        // Built from pieces so this file does not match its own patterns.
        val KEY_PATTERNS = listOf(
            "client_id value" to Regex(
                "(?i)\\b(jamendo_)?client" + "_id\\s*[=:]\\s*[\"']?[A-Za-z0-9]{6,}",
            ),
            "Google API key" to Regex("AI" + "za[0-9A-Za-z_\\-]{35}"),
            "private key" to Regex("-----BEGIN ([A-Z]+ )?PRIVATE" + " KEY-----"),
        )
    }
}
