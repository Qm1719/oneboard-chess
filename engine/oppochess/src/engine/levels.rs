//! The app's eight levels (`api.md` §2.3; initial values, final values after T22).
//!
//! The bridge turns a level number into an agent and a search call:
//! `level_spec(n)` → `spec.new_agent(seed)` → `spec.search(..)`. All levels: no tablebases,
//! no experience book. Levels 7 and 8 need a loaded NNUE network; without one the search
//! returns `SearchOutcome::NnueMissing` and never falls back to the classical evaluation.

use std::collections::HashMap;
use std::sync::atomic::AtomicBool;
use std::sync::Arc;

use crate::engine::agents_v4::{
    choose_move_cancellable, Agent, MinimaxAgent, RandomAgent, SearchOutcome, SkillConfig,
};
use crate::engine::position::Position;

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct LevelSpec {
    pub level: u8,
    /// English name; the app shows its own string resource for the level.
    pub name: &'static str,
    /// Plays a random legal move (level 1); the other evaluation fields are unused.
    pub random: bool,
    /// Needs the NNUE evaluation (levels 7–8).
    pub needs_nnue: bool,
    pub depth_cap: Option<i32>,
    /// Chance of playing the second-best root move, 0.0–1.0.
    pub second_best_chance: f64,
    pub opening_book: bool,
    pub hard_limit_ms: u64,
}

pub const MIN_LEVEL: u8 = 1;
pub const MAX_LEVEL: u8 = 8;

pub const LEVELS: [LevelSpec; 8] = [
    level(1, "Random", true, false, None, 0.0, false, 100),
    level(2, "Beginner", false, false, Some(1), 0.50, false, 500),
    level(3, "Novice", false, false, Some(2), 0.25, false, 500),
    level(4, "Casual", false, false, Some(2), 0.0, false, 1_000),
    level(5, "Improver", false, false, Some(3), 0.0, false, 1_000),
    level(6, "Club", false, false, Some(5), 0.0, true, 2_000),
    level(7, "Strong", false, true, Some(5), 0.0, true, 3_000),
    level(8, "Maximum", false, true, Some(7), 0.0, true, 5_000),
];

#[allow(clippy::too_many_arguments)]
const fn level(
    level: u8,
    name: &'static str,
    random: bool,
    needs_nnue: bool,
    depth_cap: Option<i32>,
    second_best_chance: f64,
    opening_book: bool,
    hard_limit_ms: u64,
) -> LevelSpec {
    LevelSpec {
        level,
        name,
        random,
        needs_nnue,
        depth_cap,
        second_best_chance,
        opening_book,
        hard_limit_ms,
    }
}

/// `None` outside 1..=8.
pub fn level_spec(level: u8) -> Option<&'static LevelSpec> {
    LEVELS.iter().find(|l| l.level == level)
}

impl LevelSpec {
    /// Search skill for `MinimaxAgent::with_skill`; `None` for the random level.
    pub fn skill(&self) -> Option<SkillConfig> {
        if self.random {
            return None;
        }
        Some(SkillConfig {
            no_opening_book: !self.opening_book,
            no_exp_book: true,
            no_syzygy: true,
            shallow_one_prob: 0.0,
            second_best_prob: self.second_best_chance,
            disable_nnue: !self.needs_nnue,
            quick_depth_cap: self.depth_cap,
            always_second_best: false,
            min_search_depth: 1,
        })
    }

    /// A fresh agent for this level. `seed` only affects the random level.
    pub fn new_agent(&self, seed: Option<u64>) -> Box<dyn Agent> {
        match self.skill() {
            None => Box::new(match seed {
                Some(s) => RandomAgent::with_seed(s),
                None => RandomAgent::new(),
            }),
            Some(skill) => Box::new(MinimaxAgent::with_skill(skill)),
        }
    }

    /// One move at this level: the level's depth cap and hard limit.
    pub fn search(
        &self,
        agent: &mut dyn Agent,
        pos: &Position,
        repetition: &HashMap<u64, i32>,
        key_history: &[u64],
        cancel: Arc<AtomicBool>,
    ) -> SearchOutcome {
        choose_move_cancellable(
            agent,
            pos,
            self.depth_cap,
            self.hard_limit_ms,
            repetition,
            key_history,
            cancel,
        )
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn table_matches_api_2_3() {
        // AC-36 (table)
        assert_eq!(LEVELS.len(), 8);
        for (i, l) in LEVELS.iter().enumerate() {
            assert_eq!(l.level as usize, i + 1);
        }
        let nnue: Vec<u8> = LEVELS.iter().filter(|l| l.needs_nnue).map(|l| l.level).collect();
        assert_eq!(nnue, vec![7, 8]);
        assert!(level_spec(0).is_none() && level_spec(9).is_none());
        assert!(level_spec(1).unwrap().skill().is_none());
        let s8 = level_spec(8).unwrap().skill().unwrap();
        assert!(!s8.disable_nnue && s8.quick_depth_cap == Some(7) && !s8.no_opening_book);
        let s2 = level_spec(2).unwrap().skill().unwrap();
        assert!(s2.disable_nnue && s2.no_opening_book && s2.no_syzygy && s2.no_exp_book);
        assert_eq!(s2.second_best_prob, 0.5);
    }
}
