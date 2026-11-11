//! Syzygy probing when the `syzygy` feature is off: behaves like the full
//! module with no tables found. Same public API as `syzygy_345.rs`.

use std::path::PathBuf;

pub struct SyzygyInfo {
    pub path: PathBuf,
    pub pieces: usize,
    pub wdl: i32,
    pub bestmove: Option<String>,
    pub best_wdl: i32,
    pub best_dtz: i32,
}

pub fn find_syzygy_path() -> Option<PathBuf> {
    None
}

/// Same default as the full module without `SYZYGY_MAX_PIECES`.
pub fn max_syzygy_pieces() -> usize {
    5
}

pub fn probe_bestmove(_fen: &str) -> Option<String> {
    None
}

pub fn probe_bestmoves(_fen: &str) -> Option<Vec<String>> {
    None
}

pub fn probe_info(_fen: &str) -> Option<SyzygyInfo> {
    None
}

pub fn reload_tablebases() {}
