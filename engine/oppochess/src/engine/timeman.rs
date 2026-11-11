//! Stockfish-style time management (ported from engine/stockfish/src/timeman.cpp).

use std::time::Instant;

#[derive(Debug, Clone, Copy)]
pub struct SearchTime {
    pub optimum_ms: f64,
    pub maximum_ms: f64,
    pub stm_clock_ms: f64,
    pub move_overhead_ms: u64,
    pub ponder: bool,
}

impl SearchTime {
    pub fn optimum_s(self) -> f64 {
        self.optimum_ms / 1000.0
    }

    pub fn maximum_s(self) -> f64 {
        self.maximum_ms / 1000.0
    }

    pub fn from_seconds(secs: f64, move_overhead_ms: u64) -> Self {
        let ms = (secs * 1000.0).max(1.0);
        Self {
            optimum_ms: ms,
            maximum_ms: ms,
            stm_clock_ms: ms,
            move_overhead_ms,
            ponder: false,
        }
    }
}

pub fn init(
    time_ms: i64,
    inc_ms: i64,
    movestogo: Option<u32>,
    ply: i32,
    move_overhead_ms: i64,
    ponder: bool,
    original_time_adjust: Option<f64>,
) -> Option<SearchTime> {
    if time_ms <= 0 {
        return None;
    }

    let scaled_time = time_ms;
    let centi_mtg = if movestogo.is_none_or(|m| m == 0) {
        5051i64
    } else {
        (movestogo.unwrap() as i64 * 100).min(5000)
    };
    let centi_mtg = if scaled_time < 1000 {
        (scaled_time as f64 * 5.051) as i64
    } else {
        centi_mtg
    };

    let time_left = (time_ms
        + (inc_ms * (centi_mtg - 100) - move_overhead_ms * (200 + centi_mtg)) / 100)
        .max(1);

    let (opt_scale, max_scale) = if movestogo.is_none_or(|m| m == 0) {
        let mut ota = original_time_adjust.unwrap_or(-1.0);
        if ota < 0.0 {
            ota = 0.3128 * (time_left as f64).log10() - 0.4354;
        }
        let log_time_in_sec = (scaled_time as f64 / 1000.0).log10();
        let opt_constant = (0.0032116 + 0.000321123 * log_time_in_sec).min(0.00508017);
        let max_constant = (3.3977 + 3.03950 * log_time_in_sec).max(2.94761);
        let opt_scale = (0.0121431
            + (ply as f64 + 2.94693).powf(0.461073) * opt_constant)
            .min(0.213035 * time_ms as f64 / time_left as f64)
            * ota;
        let max_scale = (6.67704f64).min(max_constant + ply as f64 / 11.9847);
        (opt_scale, max_scale)
    } else {
        let opt_scale = ((0.88 + ply as f64 / 116.4) / (centi_mtg as f64 / 100.0))
            .min(0.88 * time_ms as f64 / time_left as f64);
        let max_scale = 1.3 + 0.11 * (centi_mtg as f64 / 100.0);
        (opt_scale, max_scale)
    };

    let mut optimum_ms = opt_scale * time_left as f64;
    let maximum_ms =
        (0.825179 * time_ms as f64 - move_overhead_ms as f64).min(max_scale * optimum_ms) - 10.0;
    if ponder {
        optimum_ms += optimum_ms / 4.0;
    }

    Some(SearchTime {
        optimum_ms: optimum_ms.max(1.0),
        maximum_ms: maximum_ms.max(1.0),
        stm_clock_ms: time_ms as f64,
        move_overhead_ms: move_overhead_ms.max(0) as u64,
        ponder,
    })
}

pub fn should_stop_iteration(
    elapsed_ms: f64,
    search_time: SearchTime,
    completed_depth: i32,
    best_value: i32,
    iter_value_at_idx: i32,
    best_previous_average_score: f64,
    last_best_move_depth: i32,
    best_move_changes: u32,
    previous_time_reduction: f64,
    n_root_moves: usize,
    nodes_this_depth: u64,
    total_nodes: u64,
    static_root_gap_cp: i32,
) -> (bool, f64) {
    let mut falling_eval = (11.85
        + 2.24 * (best_previous_average_score - best_value as f64)
        + 0.93 * (iter_value_at_idx - best_value) as f64)
        / 100.0;
    falling_eval = falling_eval.clamp(0.57, 1.70);

    let k = 0.51;
    let center = last_best_move_depth as f64 + 12.15;
    let time_reduction = 0.66 + 0.85 / (0.98 + (-k * (completed_depth as f64 - center)).exp());
    let reduction = (1.43 + previous_time_reduction) / (2.28 * time_reduction);
    let best_move_instability = 1.02 + 2.14 * best_move_changes as f64;

    // SF search.cpp: when the PV move dominates node count, stop sooner.
    let nodes_effort = nodes_this_depth.saturating_mul(100_000) / total_nodes.max(1);
    let high_best_move_effort = if nodes_effort >= 93_340 { 0.76 } else { 1.0 };

    // Easy move: same best move, flat eval, optional clear static gap at root.
    let eval_stable = (best_value - iter_value_at_idx).abs() <= 12;
    let best_stable_depths = completed_depth.saturating_sub(last_best_move_depth);
    let mut easy_factor: f64 = 1.0;
    if best_move_changes == 0 && best_stable_depths >= 2 && eval_stable && completed_depth >= 4 {
        easy_factor = 0.55;
    }
    if best_move_changes == 0 && best_stable_depths >= 3 && eval_stable && completed_depth >= 5 {
        easy_factor = easy_factor.min(0.42);
    }
    if static_root_gap_cp >= 40
        && best_move_changes == 0
        && best_stable_depths >= 1
        && completed_depth >= 4
    {
        easy_factor = easy_factor.min(0.48);
    }
    if high_best_move_effort < 1.0 && easy_factor < 1.0 {
        easy_factor *= 0.88;
    }

    let mut total_time = search_time.optimum_ms
        * falling_eval
        * reduction
        * best_move_instability
        * high_best_move_effort
        * easy_factor;
    if n_root_moves == 1 {
        total_time = total_time.min(502.0);
    }

    let cap = total_time
        .min(search_time.maximum_ms)
        .min((search_time.stm_clock_ms - 2500.0).max(500.0));
    (elapsed_ms > cap, time_reduction)
}

/// Per-move ceiling from remaining clock (avoids 15–20s thinks in 5+0).
pub fn pacing_cap_ms(
    time_ms: i64,
    inc_ms: i64,
    initial_time_s: i32,
    think_cap_ms: f64,
) -> f64 {
    let rem = time_ms as f64;
    if rem <= 0.0 {
        return think_cap_ms;
    }
    let initial_ms = (initial_time_s.max(1) as f64) * 1000.0;
    let phase = (rem / initial_ms).clamp(0.06, 1.0);
    let moves_per_game = (initial_ms / 5000.0).max(16.0);
    let moves_left = moves_per_game * phase + 6.0;
    let pace = rem / moves_left;
    let mut mul = if inc_ms <= 0 { 1.05 } else { 1.25 };
    if initial_ms <= 180_000.0 {
        mul *= 0.90;
    }
    let pace_cap = pace * mul;
    let frac_cap = if inc_ms <= 0 { rem * 0.18 } else { rem * 0.28 };
    think_cap_ms.min(pace_cap).min(frac_cap).max(200.0)
}

/// Hard search deadline from allocated think time and remaining STM clock.
pub fn search_deadline(st: &SearchTime) -> Option<Instant> {
    const LICHESS_MARGIN_S: f64 = 0.5;
    let engine_oh_s = st.move_overhead_ms as f64 / 1000.0;
    let hard_cap_s = (st.stm_clock_ms / 1000.0 - 2.0 - LICHESS_MARGIN_S - engine_oh_s).max(0.05);
    let think_s = st.optimum_ms.min(st.maximum_ms) / 1000.0;
    let budget_s = (think_s - engine_oh_s).max(0.05).min(hard_cap_s);
    if budget_s > 0.0 {
        Some(Instant::now() + std::time::Duration::from_secs_f64(budget_s))
    } else {
        None
    }
}
