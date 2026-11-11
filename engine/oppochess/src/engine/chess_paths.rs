//! Resolve chess bundle paths at runtime (phone deploy: ~/chess layout).

use std::env;
use std::path::PathBuf;

pub const BIG_NNUE: &str = "nn-c288c895ea92.nnue";

fn push_unique(out: &mut Vec<PathBuf>, p: PathBuf) {
    if !out.iter().any(|x| x == &p) {
        out.push(p);
    }
}

/// Candidate roots: OPPOCHESS_CHESS_ROOT, parents of the executable, cwd.
pub fn chess_root_candidates() -> Vec<PathBuf> {
    let mut out = Vec::new();
    if let Ok(v) = env::var("OPPOCHESS_CHESS_ROOT") {
        let t = v.trim();
        if !t.is_empty() {
            push_unique(&mut out, PathBuf::from(t));
        }
    }
    if let Ok(exe) = env::current_exe() {
        if let Some(engines) = exe.parent() {
            // Typical: ~/chess/lichess-bot/engines/oppochess
            if let Some(lb) = engines.parent() {
                if let Some(root) = lb.parent() {
                    push_unique(&mut out, root.to_path_buf());
                }
                push_unique(&mut out, lb.to_path_buf());
            }
            push_unique(&mut out, engines.to_path_buf());
        }
    }
    if let Ok(cwd) = env::current_dir() {
        push_unique(&mut out, cwd.clone());
        if let Some(parent) = cwd.parent() {
            push_unique(&mut out, parent.to_path_buf());
        }
    }
    out
}

/// First existing file `root/rel` among candidate chess roots.
pub fn find_data_file(rel: &str) -> Option<PathBuf> {
    for root in chess_root_candidates() {
        let p = root.join(rel);
        if p.is_file() {
            return Some(p);
        }
    }
    None
}

pub fn default_big_nnue_path() -> PathBuf {
    if let Ok(p) = env::var("SF_NNUE_FILE") {
        let t = p.trim();
        if !t.is_empty() {
            return PathBuf::from(t);
        }
    }
    if let Ok(p) = env::var("OPPOCHESS_NNUE_PATH") {
        let t = p.trim();
        if !t.is_empty() {
            return PathBuf::from(t);
        }
    }
    let rel = format!("data/nnue/{BIG_NNUE}");
    find_data_file(&rel).unwrap_or_else(|| PathBuf::from(rel))
}

pub fn experience_book_path() -> PathBuf {
    if let Ok(p) = env::var("V4_EXPERIENCE_BOOK_PATH") {
        let t = p.trim();
        if !t.is_empty() {
            return PathBuf::from(t);
        }
    }
    find_data_file("data/experience_book.sqlite3")
        .unwrap_or_else(|| PathBuf::from("data/experience_book.sqlite3"))
}

pub fn opening_lines_db_path() -> Option<PathBuf> {
    find_data_file("data/opening_lines.sqlite3")
}
