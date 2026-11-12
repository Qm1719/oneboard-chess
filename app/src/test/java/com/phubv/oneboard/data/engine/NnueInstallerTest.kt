package com.phubv.oneboard.data.engine

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.Result
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest
import java.util.zip.GZIPOutputStream

/** api.md §7: copies when missing, skips when hashes match, re-copies on mismatch, refuses under 150 MB (AC-37). */
class NnueInstallerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val big = ByteArray(300_000) { (it * 31 % 251).toByte() }
    private val small = ByteArray(20_000) { (it % 7).toByte() }

    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun gzip(bytes: ByteArray) = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(bytes) } }.toByteArray()

    private fun manifest(bigSha: String = sha(big)) = """
        {
          "version": 1,
          "files": [
            { "name": "big.nnue", "asset": "big.nnue.gz", "bytes": ${big.size}, "sha256": "$bigSha" },
            { "name": "small.nnue", "asset": "small.nnue", "bytes": ${small.size}, "sha256": "${sha(small)}" }
          ]
        }
    """.trimIndent()

    private inner class World(
        manifestJson: String = manifest(),
        var free: Long = 1L shl 40,
        bigAsset: ByteArray = gzip(big),
    ) {
        val dir = File(tmp.root, "nnue")
        val opened = mutableListOf<String>()
        val assets = mutableMapOf(
            NnueInstaller.MANIFEST to manifestJson.toByteArray(),
            "big.nnue.gz" to bigAsset,
            "small.nnue" to small,
        )
        val installer = NnueInstaller(
            assets = { name ->
                opened += name
                (assets[name] ?: throw FileNotFoundException(name)).inputStream()
            },
            dir = dir,
            freeBytes = { free },
        )
        fun copies() = opened.count { it != NnueInstaller.MANIFEST }
    }

    @Test
    fun copiesWhenMissing_unpacksGzip_reportsProgress() {
        val w = World()
        val progress = mutableListOf<Float>()
        val result = w.installer.install { progress += it }

        assertEquals(Result.Ok(File(w.dir, "big.nnue").path), result)
        assertArrayEquals(big, File(w.dir, "big.nnue").readBytes())
        assertArrayEquals(small, File(w.dir, "small.nnue").readBytes())
        assertEquals(0f, progress.first())
        assertEquals(1f, progress.last())
        assertEquals(progress.sorted(), progress)
        assertFalse(w.dir.listFiles()!!.any { it.name.endsWith(".part") })
    }

    @Test
    fun usesTheAssetAsPackaged_whenTheBuildUnpackedTheGzip() {
        // AGP unpacks `.gz` assets: the APK holds `big.nnue`, not `big.nnue.gz`.
        val w = World()
        w.assets.remove("big.nnue.gz")
        w.assets["big.nnue"] = big

        assertTrue(w.installer.install() is Result.Ok)
        assertArrayEquals(big, File(w.dir, "big.nnue").readBytes())
    }

    @Test
    fun skipsWhenHashesMatch() {
        val w = World()
        w.installer.install()
        w.opened.clear()
        var progressCalls = 0

        val result = w.installer.install { progressCalls++ }

        assertTrue(result is Result.Ok)
        assertEquals(0, w.copies())
        assertEquals(0, progressCalls)
    }

    @Test
    fun recopiesOnMismatch_sameSize() {
        val w = World()
        w.installer.install()
        val target = File(w.dir, "big.nnue")
        target.writeBytes(big.copyOf().also { it[1234] = (it[1234] + 1).toByte() })
        w.opened.clear()

        assertTrue(w.installer.install() is Result.Ok)
        assertFalse("the intact small network is not copied again", "small.nnue" in w.opened)
        assertTrue("big.nnue.gz" in w.opened)
        assertArrayEquals(big, target.readBytes())
    }

    @Test
    fun recopiesWhenTruncated() {
        val w = World()
        w.installer.install()
        File(w.dir, "small.nnue").writeBytes(small.copyOf(100))

        assertTrue(w.installer.install() is Result.Ok)
        assertArrayEquals(small, File(w.dir, "small.nnue").readBytes())
    }

    @Test
    fun refusesUnder150MbFree_beforeAnyCopy() {
        val w = World(free = NnueInstaller.MIN_FREE_BYTES - 1)

        assertEquals(Result.Err(AppError.NotEnoughStorage), w.installer.install())
        assertEquals(0, w.copies())
        assertFalse(File(w.dir, "big.nnue").exists())
    }

    @Test
    fun lowStorageDoesNotMatterWhenNothingIsCopied() {
        val w = World()
        w.installer.install()
        w.free = 0

        assertTrue(w.installer.install() is Result.Ok)
    }

    @Test
    fun damagedAsset_isUnavailable_andLeavesNoFile() {
        val w = World(manifestJson = manifest(bigSha = "0".repeat(64)))

        assertEquals(Result.Err(AppError.StrongEvalUnavailable), w.installer.install())
        assertFalse(File(w.dir, "big.nnue").exists())
        assertFalse(File(w.dir, "big.nnue.part").exists())
    }

    @Test
    fun corruptGzip_isUnavailable() {
        val w = World(bigAsset = gzip(big).copyOf(1_000))

        assertEquals(Result.Err(AppError.StrongEvalUnavailable), w.installer.install())
        assertFalse(File(w.dir, "big.nnue").exists())
    }

    @Test
    fun missingManifest_isUnavailable() {
        val w = World()
        w.assets.remove(NnueInstaller.MANIFEST)

        assertEquals(Result.Err(AppError.StrongEvalUnavailable), w.installer.install())
    }

    @Test
    fun parseManifest_readsFields_andRejectsBadInput() {
        val files = NnueInstaller.parseManifest(manifest())!!
        assertEquals(listOf("big.nnue", "small.nnue"), files.map { it.name })
        assertEquals(big.size.toLong(), files[0].bytes)
        assertEquals("big.nnue.gz", files[0].asset)

        assertNull(NnueInstaller.parseManifest("{}"))
        assertNull(NnueInstaller.parseManifest("""{"files": []}"""))
        assertNull(NnueInstaller.parseManifest("""{"files": [{"name": "a"}]}"""))
    }

    @Test
    fun shippedManifest_matchesTheAssets() {
        // The real assets/nnue: both networks listed, the big one gzipped, sizes and hashes as committed.
        val assets = generateSequence(File("src/main/assets/nnue").absoluteFile) { null }
            .firstOrNull { it.isDirectory } ?: File("app/src/main/assets/nnue")
        val files = NnueInstaller.parseManifest(File(assets, NnueInstaller.MANIFEST).readText())!!
        assertEquals(2, files.size)
        for (f in files) {
            assertTrue("${f.asset} missing", File(assets, f.asset).isFile)
            assertEquals(f.name + if (f.asset.endsWith(".gz")) ".gz" else "", f.asset)
            assertTrue(f.name.startsWith("nn-") && f.sha256.startsWith(f.name.removePrefix("nn-").removeSuffix(".nnue")))
        }
        val small = files.single { !it.asset.endsWith(".gz") }
        assertEquals(small.sha256, NnueInstaller.sha256Of(File(assets, small.asset)))
        assertEquals(small.bytes, File(assets, small.asset).length())
    }
}
