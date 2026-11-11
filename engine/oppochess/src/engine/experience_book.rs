//! Experience book SQLite lookups (mirrors engine/experience_book.py).
//! Reloads automatically when the DB file changes on disk.

use std::fs;
use std::path::PathBuf;
use std::time::UNIX_EPOCH;

use crate::engine::chess_paths;
use crate::engine::position::Position;
use rusqlite::{Connection, OpenFlags};
use std::sync::Mutex;

struct ConnState {
    path: PathBuf,
    mtime: u64,
    conn: Connection,
}

static CONN: Mutex<Option<ConnState>> = Mutex::new(None);

fn experience_book_enabled() -> bool {
    match std::env::var("V4_EXPERIENCE_BOOK") {
        Ok(v) => matches!(
            v.trim().to_ascii_lowercase().as_str(),
            "1" | "true" | "yes" | "on"
        ),
        Err(_) => true,
    }
}

pub fn keyhex(pos: &Position) -> String {
    format!("{:016x}", pos.key)
}

fn file_mtime(path: &PathBuf) -> Option<u64> {
    let modified = fs::metadata(path).ok()?.modified().ok()?;
    Some(
        modified
            .duration_since(UNIX_EPOCH)
            .ok()?
            .as_secs(),
    )
}

fn open_conn(path: &PathBuf) -> Option<Connection> {
    Connection::open_with_flags(path, OpenFlags::SQLITE_OPEN_READ_ONLY).ok()
}

fn ensure_conn() -> Option<()> {
    let path = chess_paths::experience_book_path();
    if !path.is_file() {
        if let Ok(mut g) = CONN.lock() {
            *g = None;
        }
        return None;
    }
    let mtime = file_mtime(&path).unwrap_or(0);
    let mut g = CONN.lock().ok()?;
    let reload = match g.as_ref() {
        None => true,
        Some(s) => s.path != path || s.mtime != mtime,
    };
    if reload {
        let conn = open_conn(&path)?;
        *g = Some(ConnState { path, mtime, conn });
    }
    Some(())
}

/// Force reconnect on next lookup (e.g. after editing the DB).
pub fn reload() {
    if let Ok(mut g) = CONN.lock() {
        *g = None;
    }
}

pub fn lookup_uci(pos: &Position) -> Option<String> {
    if !experience_book_enabled() {
        return None;
    }
    ensure_conn()?;
    let key = keyhex(pos);
    let g = CONN.lock().ok()?;
    let con = &g.as_ref()?.conn;
    let mut stmt = con.prepare("SELECT uci FROM book WHERE key = ?1").ok()?;
    let uci: String = stmt.query_row([&key], |row| row.get(0)).ok()?;
    let uci = uci.trim().to_string();
    if uci.is_empty() {
        None
    } else {
        Some(uci)
    }
}
