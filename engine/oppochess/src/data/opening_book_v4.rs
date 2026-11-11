//! Opening book with randomized choice (mirrors data/opening_book_v4.py).

use crate::data::opening_lines_embedded::BUILTIN_LINES;
#[cfg(feature = "expbook")]
use crate::engine::chess_paths;
use crate::engine::position::{Move, Position, START_FEN, BLACK};
use rand::seq::SliceRandom;
use std::collections::HashMap;
#[cfg(feature = "expbook")]
use std::fs;
use std::path::PathBuf;
use std::sync::{Mutex, OnceLock};
#[cfg(feature = "expbook")]
use std::time::UNIX_EPOCH;

type Book = HashMap<String, Vec<String>>;

struct MergedCache {
    sql_mtime: Option<(PathBuf, u64)>,
    book: Book,
}

static MERGED: OnceLock<Mutex<MergedCache>> = OnceLock::new();
static BLACK_REPLY: OnceLock<Book> = OnceLock::new();

fn book_key_from_fen(fen: &str) -> String {
    fen.split_whitespace().take(3).collect::<Vec<_>>().join(" ")
}

fn book_key(pos: &Position) -> String {
    book_key_from_fen(&pos.to_fen())
}

fn uci_to_move(pos: &Position, uci: &str) -> Option<Move> {
    pos.find_move_uci(uci)
}

fn build_book(lines: &[&[&str]]) -> Book {
    let mut book = Book::new();
    for line in lines {
        let mut pos = Position::from_fen(START_FEN).expect("startpos");
        for uci in *line {
            let k = book_key(&pos);
            let entry = book.entry(k).or_default();
            if !entry.iter().any(|x| x == uci) {
                entry.push(uci.to_string());
            }
            let Some(mv) = uci_to_move(&pos, uci) else {
                break;
            };
            pos.push(mv);
        }
    }
    book
}

const BLACK_REPLY_LINES: &[&[&str]] = &[
    &["d2d4", "g8f6", "c2c4", "d7d6", "b1c3", "c8g4", "h2h3", "g4h5", "d1b3", "b8c6"],
    &["c2c4", "g8f6", "b1c3", "e7e6", "g1f3", "d7d5", "d2d4", "f8b4", "c1d2", "e8g8"],
    &["c2c4", "c7c5", "g1f3", "b8c6", "b1c3", "g7g6", "g2g3", "f8g7", "f1g2", "e7e6"],
    &["g1f3", "d7d5", "g2g3", "g8f6", "f1g2", "e7e6", "e1g1", "f8e7", "d2d3", "e8g8"],
    &["g1f3", "g8f6", "c2c4", "e7e6", "g2g3", "d7d5", "f1g2", "f8e7", "e1g1", "e8g8"],
    &["g2g3", "c7c5", "f1g2", "g8f6", "c2c4", "d7d5", "c4d5", "f6d5", "d2d4", "c5d4"],
    &["g2g3", "c7c5", "f1g2", "g8f6", "c2c4", "d7d5", "c4d5", "f6d5", "b1c3", "d5c7"],
    &["b2b3", "e7e5", "c1b2", "b8c6", "g1f3", "g8f6", "e2e3", "f8d6", "f1b5", "e8g8"],
    &["b2b3", "d7d5", "c1b2", "g8f6", "g1f3", "e7e6", "e2e3", "f8e7", "f1e2", "e8g8"],
    &["f2f4", "d7d5", "g1f3", "g8f6", "e2e3", "c7c5", "f1b5", "b8c6", "e1g1", "e7e6"],
];

fn black_reply_book() -> &'static Book {
    BLACK_REPLY.get_or_init(|| build_book(BLACK_REPLY_LINES))
}

#[cfg(feature = "expbook")]
fn load_sqlite_lines() -> Vec<Vec<String>> {
    let Some(path) = chess_paths::opening_lines_db_path() else {
        return Vec::new();
    };
    let Ok(con) = rusqlite::Connection::open_with_flags(
        &path,
        rusqlite::OpenFlags::SQLITE_OPEN_READ_ONLY,
    ) else {
        return Vec::new();
    };
    let Ok(mut stmt) = con.prepare("SELECT uci_space FROM book_lines ORDER BY id") else {
        return Vec::new();
    };
    let rows = stmt
        .query_map([], |row| row.get::<_, String>(0))
        .ok();
    let Some(rows) = rows else {
        return Vec::new();
    };
    rows.filter_map(|r| r.ok())
        .map(|s| s.split_whitespace().map(String::from).collect())
        .filter(|v: &Vec<String>| !v.is_empty())
        .collect()
}

/// Without `expbook` the book is the embedded lines only.
#[cfg(not(feature = "expbook"))]
fn load_sqlite_lines() -> Vec<Vec<String>> {
    Vec::new()
}

fn merged_book() -> Book {
    let mut book = build_book(BUILTIN_LINES);
    for line in load_sqlite_lines() {
        let refs: Vec<&str> = line.iter().map(String::as_str).collect();
        let extra = build_book(&[refs.as_slice()]);
        for (k, v) in extra {
            let entry = book.entry(k).or_default();
            for uci in v {
                if !entry.contains(&uci) {
                    entry.push(uci);
                }
            }
        }
    }
    book
}

#[cfg(feature = "expbook")]
fn opening_sql_mtime() -> Option<(PathBuf, u64)> {
    let path = chess_paths::opening_lines_db_path()?;
    let secs = fs::metadata(&path)
        .ok()?
        .modified()
        .ok()?
        .duration_since(UNIX_EPOCH)
        .ok()?
        .as_secs();
    Some((path, secs))
}

#[cfg(not(feature = "expbook"))]
fn opening_sql_mtime() -> Option<(PathBuf, u64)> {
    None
}

fn refresh_merged_if_needed(cache: &mut MergedCache) {
    let cur = opening_sql_mtime();
    if cache.sql_mtime == cur && !cache.book.is_empty() {
        return;
    }
    cache.sql_mtime = cur;
    cache.book = merged_book();
}

fn get_merged_cache() -> &'static Mutex<MergedCache> {
    MERGED.get_or_init(|| {
        let mut c = MergedCache {
            sql_mtime: None,
            book: merged_book(),
        };
        c.sql_mtime = opening_sql_mtime();
        Mutex::new(c)
    })
}

/// Force reload of `opening_lines.sqlite3` on next book lookup.
pub fn reload_opening_lines() {
    if let Some(m) = MERGED.get() {
        if let Ok(mut cache) = m.lock() {
            cache.sql_mtime = None;
            cache.book.clear();
        }
    }
}

pub fn pick_book_move(pos: &Position, max_fullmove: u16) -> Option<Move> {
    if pos.fullmove > max_fullmove {
        return None;
    }

    if pos.side == BLACK {
        if let Some(moves) = black_reply_book().get(&book_key(pos)) {
            for uci in moves {
                if let Some(mv) = uci_to_move(pos, uci) {
                    return Some(mv);
                }
            }
        }
    }

    let mut cache = get_merged_cache().lock().unwrap();
    refresh_merged_if_needed(&mut cache);
    let moves = cache.book.get(&book_key(pos))?;
    if pos.side == BLACK {
        for uci in moves {
            if let Some(mv) = uci_to_move(pos, uci) {
                return Some(mv);
            }
        }
        return None;
    }

    let mut legal = Vec::new();
    for uci in moves {
        if let Some(mv) = uci_to_move(pos, uci) {
            legal.push(mv);
        }
    }
    if legal.is_empty() {
        return None;
    }
    let mut rng = rand::thread_rng();
    legal.choose(&mut rng).copied()
}
