//! Transposition table (mirrors engine/tt.py).

use crate::engine::position::Move;
use std::collections::HashMap;
use std::sync::Mutex;

pub const TT_EXACT: u8 = 0;
pub const TT_LOWER: u8 = 1;
pub const TT_UPPER: u8 = 2;

#[derive(Clone, Copy)]
pub struct TTEntry {
    pub depth: i32,
    pub score: i32,
    pub flag: u8,
    pub best: Option<Move>,
}

pub struct TranspositionTable {
    max: usize,
    d: Mutex<HashMap<u64, TTEntry>>,
}

impl TranspositionTable {
    pub fn new(max_size: usize) -> Self {
        Self {
            max: max_size,
            d: Mutex::new(HashMap::new()),
        }
    }

    pub fn clear(&self) {
        self.d.lock().unwrap().clear();
    }

    pub fn probe(&self, key: u64, depth: i32, alpha: i32, beta: i32) -> (bool, i32, Option<Move>) {
        let d = self.d.lock().unwrap();
        let Some(e) = d.get(&key) else {
            return (false, 0, None);
        };
        if e.depth >= depth {
            if e.flag == TT_EXACT {
                return (true, e.score, e.best);
            }
            if e.flag == TT_LOWER && e.score >= beta {
                return (true, e.score, e.best);
            }
            if e.flag == TT_UPPER && e.score <= alpha {
                return (true, e.score, e.best);
            }
        }
        (false, 0, e.best)
    }

    pub fn store(&self, key: u64, depth: i32, score: i32, flag: u8, best: Option<Move>) {
        let mut d = self.d.lock().unwrap();
        if let Some(e) = d.get(&key) {
            if depth >= e.depth {
                d.insert(
                    key,
                    TTEntry {
                        depth,
                        score,
                        flag,
                        best,
                    },
                );
            }
        } else {
            if d.len() >= self.max {
                return;
            }
            d.insert(
                key,
                TTEntry {
                    depth,
                    score,
                    flag,
                    best,
                },
            );
        }
    }
}

impl Default for TranspositionTable {
    fn default() -> Self {
        Self::new(1_000_000)
    }
}
