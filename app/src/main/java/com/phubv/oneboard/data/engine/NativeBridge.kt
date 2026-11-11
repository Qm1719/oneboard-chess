package com.phubv.oneboard.data.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * JNI entry points of `liboneboard_engine.so` (api.md §2). Every call blocks: call it only
 * from `data/engine`, never on the main thread. Responses are the text format of api.md §2.1;
 * parsing and the AppError mapping arrive with NativeChessEngine (T07).
 */
internal object NativeBridge {
    init { System.loadLibrary("oneboard_engine") }      // UnsatisfiedLinkError → EngineUnavailable

    @JvmStatic external fun nativeVersion(): String
    @JvmStatic external fun nativeSnapshot(startFen: String, movesUci: String): String
    @JvmStatic external fun nativeBestMove(startFen: String, movesUci: String, level: Int, searchId: Long): String
    @JvmStatic external fun nativeStop(searchId: Long)
    @JvmStatic external fun nativePerft(fen: String, depth: Int): Long     // -1 on error
    @JvmStatic external fun nativeInitNnue(bigNetPath: String): String     // "ok" or "err\ncode=nnue_load|nnue_not_built"
}

/** Result of the temporary T05 debug check: the version line and perft(start, 3), expected 8,902. */
internal data class EngineDebugCheck(val version: String, val perftStart3: Long)

private const val START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"

/**
 * Temporary (T05; replaced by the engine self-test of T21). Runs off the main thread.
 * Returns null when the native library cannot be loaded (AC-29, library-missing path).
 */
internal suspend fun runEngineDebugCheck(): EngineDebugCheck? = withContext(Dispatchers.Default) {
    try {
        EngineDebugCheck(NativeBridge.nativeVersion(), NativeBridge.nativePerft(START_FEN, 3))
    } catch (e: LinkageError) {
        // UnsatisfiedLinkError on the first use, NoClassDefFoundError on later ones.
        null
    }
}
