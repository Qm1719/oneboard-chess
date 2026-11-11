//! UCI engine wrapper around agents_v4.

use std::collections::HashMap;
use std::sync::atomic::AtomicBool;
use std::sync::Arc;

use crate::engine::agents_v4::Agent;
use crate::engine::position::{Move, Position, START_FEN};
use crate::engine::timeman::{self, SearchTime};

#[derive(Clone, Copy)]
pub struct ThinkCaps {
    pub bullet_ms: u64,
    pub blitz_ms: u64,
    pub rapid_ms: u64,
    pub classical_ms: u64,
}

impl Default for ThinkCaps {
    fn default() -> Self {
        Self {
            bullet_ms: 3_000,
            blitz_ms: 5_000,
            rapid_ms: 15_000,
            classical_ms: 30_000,
        }
    }
}

pub struct UciEngine {
    pos: Position,
    agent: Box<dyn Agent>,
    level: u8,
    time_limit_s: Option<f64>,
    depth_limit: Option<i32>,
    search_time: Option<SearchTime>,
    repetition: HashMap<u64, i32>,
    key_history: Vec<u64>,
    think_caps: ThinkCaps,
    think_floor_ms: u64,
    initial_time_s: i32,
    increment_s: i32,
    game_id: String,
    /// Lichess-bot `move_overhead` (ms) — engine must finish before STM clock minus this margin.
    lichess_move_overhead_ms: f64,
}

impl UciEngine {
    pub fn new(level: u8) -> Self {
        let pos = Position::from_fen(START_FEN).expect("startpos");
        let mut repetition = HashMap::new();
        repetition.insert(pos.key, 1);
        let key_history = vec![pos.key];
        Self {
            pos,
            agent: crate::engine::agents_v4::get_agent(level),
            level,
            time_limit_s: None,
            depth_limit: None,
            search_time: None,
            repetition,
            key_history,
            think_caps: ThinkCaps::default(),
            think_floor_ms: 0,
            initial_time_s: 300,
            increment_s: 0,
            game_id: String::new(),
            lichess_move_overhead_ms: 2000.0,
        }
    }

    pub fn set_level(&mut self, level: u8) {
        self.level = level.clamp(1, 10);
        self.agent = crate::engine::agents_v4::get_agent(self.level);
    }

    pub fn new_game(&mut self) {
        self.pos = Position::from_fen(START_FEN).expect("startpos");
        self.agent = crate::engine::agents_v4::get_agent(self.level);
        self.repetition.clear();
        self.repetition.insert(self.pos.key, 1);
        self.key_history.clear();
        self.key_history.push(self.pos.key);
    }

    fn track_rep(&mut self, key: u64) {
        *self.repetition.entry(key).or_insert(0) += 1;
    }

    fn rebuild_repetition(&mut self, start: Position, moves: &[&str]) {
        self.pos = start;
        self.repetition.clear();
        self.key_history.clear();
        self.track_rep(self.pos.key);
        self.key_history.push(self.pos.key);
        for u in moves {
            if let Some(mv) = self.pos.find_move_uci(u) {
                self.pos.push(mv);
                self.track_rep(self.pos.key);
                self.key_history.push(self.pos.key);
            }
        }
    }

    pub fn set_position_startpos(&mut self, moves: &[&str]) {
        let start = Position::from_fen(START_FEN).expect("startpos");
        self.rebuild_repetition(start, moves);
    }

    pub fn set_position_fen(&mut self, fen: &str, moves: &[&str]) -> Result<(), String> {
        let start = Position::from_fen(fen).map_err(|e| e.to_string())?;
        self.rebuild_repetition(start, moves);
        Ok(())
    }

    pub fn apply_uci_moves(&mut self, uci_moves: &[&str]) {
        for u in uci_moves {
            if let Some(mv) = self.pos.find_move_uci(u) {
                self.pos.push(mv);
                self.track_rep(self.pos.key);
                self.key_history.push(self.pos.key);
            }
        }
    }

    pub fn set_go_time_ms(&mut self, ms: u64) {
        self.time_limit_s = Some(ms as f64 / 1000.0);
    }

    pub fn set_go_search_time(&mut self, st: SearchTime) {
        self.time_limit_s = Some(st.maximum_s());
        self.search_time = Some(st);
    }

    pub fn clear_go_time(&mut self) {
        self.time_limit_s = None;
        self.depth_limit = None;
        self.search_time = None;
    }

    pub fn set_go_depth(&mut self, depth: i32) {
        self.depth_limit = Some(depth.max(1));
    }

    pub fn set_think_cap_bullet_ms(&mut self, ms: u64) {
        self.think_caps.bullet_ms = ms;
    }

    pub fn set_think_cap_blitz_ms(&mut self, ms: u64) {
        self.think_caps.blitz_ms = ms;
    }

    pub fn set_think_cap_rapid_ms(&mut self, ms: u64) {
        self.think_caps.rapid_ms = ms;
    }

    pub fn set_think_cap_classical_ms(&mut self, ms: u64) {
        self.think_caps.classical_ms = ms;
    }

    pub fn set_think_floor_ms(&mut self, ms: u64) {
        self.think_floor_ms = ms;
    }

    pub fn set_initial_time_s(&mut self, secs: i32) {
        self.initial_time_s = secs.max(1);
    }

    pub fn set_increment_s(&mut self, secs: i32) {
        self.increment_s = secs.max(0);
    }

    pub fn set_lichess_move_overhead_ms(&mut self, ms: f64) {
        self.lichess_move_overhead_ms = ms.max(0.0);
    }

    pub fn set_game_id(&mut self, id: String) {
        self.game_id = id;
    }

    pub fn game_id(&self) -> &str {
        &self.game_id
    }

    fn tc_category(&self) -> &'static str {
        let t = self.initial_time_s;
        if t <= 180 {
            "bullet"
        } else if t <= 600 {
            "blitz"
        } else if t <= 1800 {
            "rapid"
        } else {
            "classical"
        }
    }

    fn cap_s(&self) -> f64 {
        let ms = match self.tc_category() {
            "bullet" => self.think_caps.bullet_ms,
            "blitz" => self.think_caps.blitz_ms,
            "rapid" => self.think_caps.rapid_ms,
            _ => self.think_caps.classical_ms,
        };
        ms as f64 / 1000.0
    }

    fn game_ply(&self) -> i32 {
        let fm = self.pos.fullmove.max(1) as i32;
        let base = (fm - 1) * 2;
        if self.pos.side == 0 {
            base
        } else {
            base + 1
        }
    }

    /// Per-move search budget from a `go` command (Stockfish timeman + ThinkCap floor/cap).
    pub fn budget_from_go(
        &self,
        movetime_ms: Option<u64>,
        wtime_ms: Option<u64>,
        btime_ms: Option<u64>,
        winc_ms: Option<u64>,
        binc_ms: Option<u64>,
        movestogo: Option<u32>,
        ponder: bool,
    ) -> SearchTime {
        let floor_ms = self.think_floor_ms as f64;
        let overhead = 120i64;
        let lichess_oh = self.lichess_move_overhead_ms;

        if let Some(ms) = movetime_ms.filter(|&m| m > 0) {
            let mut st = SearchTime::from_seconds(ms as f64 / 1000.0, overhead as u64);
            st.stm_clock_ms = ms as f64;
            st.optimum_ms = st.optimum_ms.max(floor_ms);
            st.maximum_ms = st.maximum_ms.max(floor_ms);
            return st;
        }

        let stm_white = self.pos.side == 0;
        let time_ms = if stm_white {
            wtime_ms.unwrap_or(0) as i64
        } else {
            btime_ms.unwrap_or(0) as i64
        };
        let inc_ms = if stm_white {
            winc_ms.unwrap_or(0) as i64
        } else {
            binc_ms.unwrap_or(0) as i64
        };

        let rem_ms = if time_ms > 0 {
            time_ms as f64
        } else {
            self.cap_s() * 1000.0
        };
        let cap_ms = self.cap_s() * 1000.0;
        let paced_cap_ms =
            timeman::pacing_cap_ms(time_ms, inc_ms, self.initial_time_s, cap_ms);

        let mut st = timeman::init(
            time_ms.max(1),
            inc_ms,
            movestogo,
            self.game_ply(),
            overhead,
            ponder,
            None,
        )
        .unwrap_or_else(|| SearchTime::from_seconds(rem_ms / 1000.0, overhead as u64));

        st.optimum_ms = st.optimum_ms.max(floor_ms).min(paced_cap_ms).min(rem_ms);
        st.maximum_ms = st
            .maximum_ms
            .max(floor_ms)
            .min(paced_cap_ms)
            .min(rem_ms)
            .max(st.optimum_ms);
        st.move_overhead_ms = overhead as u64;
        st.stm_clock_ms = time_ms.max(0) as f64;
        let safe_stm_ms = (st.stm_clock_ms - lichess_oh).max(500.0);
        st.optimum_ms = st.optimum_ms.min(safe_stm_ms);
        st.maximum_ms = st.maximum_ms.min(safe_stm_ms).max(st.optimum_ms);
        st
    }

    pub fn best_move(&mut self) -> Option<Move> {
        self.agent.choose_move(
            &self.pos,
            self.time_limit_s,
            self.depth_limit,
            Some(&self.repetition),
            Some(&self.key_history),
            self.search_time,
        )
    }

    /// Search in background during opponent's turn (no move returned; TT warmup).
    pub fn ponder_search(&mut self, cancel: Arc<AtomicBool>) {
        self.agent.ponder(
            &self.pos,
            cancel,
            self.search_time,
        );
    }

    pub fn fen(&self) -> String {
        self.pos.to_fen()
    }

    pub fn last_info_string(&self) -> Option<&str> {
        self.agent.last_info_string()
    }

    pub fn repetition_counts(&self) -> &HashMap<u64, i32> {
        &self.repetition
    }
}

pub fn uci_string(mv: &Move) -> String {
    mv.uci()
}
