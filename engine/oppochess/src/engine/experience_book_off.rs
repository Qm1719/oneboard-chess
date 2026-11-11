//! Experience book when the `expbook` feature is off: no SQLite, never a hit.
//! Same public API as `experience_book.rs`.

use crate::engine::position::Position;

pub fn keyhex(pos: &Position) -> String {
    format!("{:016x}", pos.key)
}

pub fn reload() {}

pub fn lookup_uci(_pos: &Position) -> Option<String> {
    None
}
