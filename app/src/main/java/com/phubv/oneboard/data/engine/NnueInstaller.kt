package com.phubv.oneboard.data.engine

import android.annotation.SuppressLint
import android.content.Context
import android.os.storage.StorageManager
import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.Result
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Puts the two NNUE network files where Stockfish's loader can open them (architecture.md §6.1,
 * AC-37): from `assets/nnue/` in the APK to `noBackupFilesDir/nnue/`, checked against the sizes
 * and SHA-256 in `assets/nnue/nnue.json`.
 *
 * - A file already in place with the right size and hash is not copied again.
 * - A missing or damaged file is copied (again). The big network is stored gzipped in the repo
 *   (GitHub refuses files over 100 MB). The Android build unpacks `.gz` assets when it packages
 *   them (measured with AGP 9.5: the APK holds `nn-c288c895ea92.nnue`, zip-deflated), so the
 *   unpacked name is tried first; a `.gz` asset, if present, is unpacked on the way.
 * - With less than [MIN_FREE_BYTES] free before a copy: [AppError.NotEnoughStorage].
 * - Anything else that goes wrong: [AppError.StrongEvalUnavailable].
 *
 * Blocking: call it off the main thread. Not thread-safe: the engine calls it under a lock.
 */
@Singleton
class NnueInstaller internal constructor(
    private val assets: AssetSource,
    private val dir: File,
    private val freeBytes: (File) -> Long,
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(
        assets = AssetSource { name -> context.assets.open("$ASSET_DIR/$name") },
        dir = File(context.noBackupFilesDir, ASSET_DIR),
        freeBytes = { dir -> allocatableBytes(context, dir) },
    )

    /** Opens a file under `assets/nnue/`. */
    fun interface AssetSource {
        @Throws(IOException::class)
        fun open(name: String): InputStream
    }

    internal data class NetFile(val name: String, val asset: String, val bytes: Long, val sha256: String)

    /**
     * Makes sure both files are in place. [onProgress] gets the share copied (0–1) and is called
     * only when something is copied. Returns the path of the big network for `nativeInitNnue`
     * (the first file of the manifest; the small one sits in the same directory).
     */
    fun install(onProgress: (Float) -> Unit = {}): Result<String, AppError> {
        val files = try {
            parseManifest(assets.open(MANIFEST).use { it.readBytes().decodeToString() })
        } catch (e: IOException) {
            null
        } ?: return Result.Err(AppError.StrongEvalUnavailable)

        if (!dir.isDirectory && !dir.mkdirs()) return Result.Err(AppError.StrongEvalUnavailable)
        val bigPath = File(dir, files.first().name).path

        val pending = files.filterNot { isInPlace(it) }
        if (pending.isEmpty()) return Result.Ok(bigPath)
        if (freeBytes(dir) < MIN_FREE_BYTES) return Result.Err(AppError.NotEnoughStorage)

        val total = pending.sumOf { it.bytes }.coerceAtLeast(1)
        var done = 0L
        onProgress(0f)
        for (file in pending) {
            val copied = copy(file) { n ->
                done += n
                onProgress((done.toFloat() / total).coerceIn(0f, 1f))
            }
            if (copied is Result.Err) return copied
        }
        return Result.Ok(bigPath)
    }

    private fun isInPlace(file: NetFile): Boolean {
        val target = File(dir, file.name)
        if (!target.isFile || target.length() != file.bytes) return false
        return try {
            sha256Of(target) == file.sha256
        } catch (e: IOException) {
            false
        }
    }

    /** Copies through a `.part` file, so a crash or a full disk never leaves a half file in place. */
    private fun copy(file: NetFile, onBytes: (Long) -> Unit): Result<Unit, AppError> {
        val target = File(dir, file.name)
        val part = File(dir, file.name + PART_SUFFIX)
        val digest = MessageDigest.getInstance("SHA-256")
        var written = 0L
        try {
            openAsset(file).use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(BUFFER_BYTES)
                    var pendingReport = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        written += n
                        pendingReport += n
                        if (pendingReport >= REPORT_EVERY_BYTES) {
                            onBytes(pendingReport)
                            pendingReport = 0
                        }
                        if (written > file.bytes) break // larger than the manifest says: damaged
                    }
                    if (pendingReport > 0) onBytes(pendingReport)
                }
            }
        } catch (e: IOException) {
            part.delete()
            return Result.Err(
                if (freeBytes(dir) < file.bytes - written) AppError.NotEnoughStorage else AppError.StrongEvalUnavailable,
            )
        }
        if (written != file.bytes || digest.digest().toHex() != file.sha256) {
            part.delete()
            return Result.Err(AppError.StrongEvalUnavailable)
        }
        target.delete()
        if (!part.renameTo(target)) {
            part.delete()
            return Result.Err(AppError.StrongEvalUnavailable)
        }
        return Result.Ok(Unit)
    }

    private fun openAsset(file: NetFile): InputStream {
        if (!file.asset.endsWith(GZIP_SUFFIX)) return assets.open(file.asset)
        val unpacked = try {
            assets.open(file.asset.removeSuffix(GZIP_SUFFIX))
        } catch (e: FileNotFoundException) {
            null
        }
        return unpacked ?: GZIPInputStream(assets.open(file.asset), BUFFER_BYTES)
    }

    internal companion object {
        const val ASSET_DIR = "nnue"
        const val MANIFEST = "nnue.json"
        /** AC-37: below this, levels 7–8 are refused before any copy. */
        const val MIN_FREE_BYTES = 150L * 1024 * 1024
        private const val PART_SUFFIX = ".part"
        private const val GZIP_SUFFIX = ".gz"
        private const val BUFFER_BYTES = 64 * 1024
        private const val REPORT_EVERY_BYTES = 1L * 1024 * 1024

        private val OBJECT = Regex("""\{[^{}]*\}""")

        /**
         * The `files` list of `nnue.json`; null if it is malformed or empty. A small hand parser:
         * the manifest is ours, and no JSON library is on the dependency list for the JVM tests.
         */
        fun parseManifest(json: String): List<NetFile>? {
            val list = json.substringAfter("\"files\"", "").ifEmpty { return null }
            val files = mutableListOf<NetFile>()
            for (obj in OBJECT.findAll(list)) {
                val text = obj.value
                files += NetFile(
                    name = stringField(text, "name") ?: return null,
                    asset = stringField(text, "asset") ?: return null,
                    bytes = numberField(text, "bytes") ?: return null,
                    sha256 = stringField(text, "sha256")?.lowercase() ?: return null,
                )
            }
            return files.ifEmpty { null }
        }

        private fun stringField(obj: String, key: String): String? =
            Regex(""""$key"\s*:\s*"([^"]*)"""").find(obj)?.groupValues?.get(1)

        private fun numberField(obj: String, key: String): Long? =
            Regex(""""$key"\s*:\s*(\d+)""").find(obj)?.groupValues?.get(1)?.toLongOrNull()

        /**
         * Free space the system can give the app, counting cache it may clear (API 26+); the plain
         * free space if the volume cannot be resolved.
         */
        @SuppressLint("UsableSpace")
        private fun allocatableBytes(context: Context, dir: File): Long = try {
            val storage = context.getSystemService(StorageManager::class.java)
            storage.getAllocatableBytes(storage.getUuidForPath(dir))
        } catch (e: IOException) {
            dir.usableSpace
        }

        fun sha256Of(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(BUFFER_BYTES)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    digest.update(buf, 0, n)
                }
            }
            return digest.digest().toHex()
        }

        private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
    }
}
