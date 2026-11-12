package com.phubv.oneboard.data.engine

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
