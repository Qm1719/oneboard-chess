//! Short mate prover + endgame TB conversion heuristics (mirrors agents_v4.py).

use std::collections::HashMap;
use std::time::Instant;

use crate::engine::agents_v4::search_cancelled;
use crate::engine::position::{Move, Position, WHITE};
use crate::engine::see::{is_capture, see};
use crate::engine::syzygy_345;

/// Mate-mode switches. The desktop UCI build reads them from the environment once per
/// search (`from_env`); the phone path uses `DEFAULT` and never reads the environment.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct MateModeConfig {
    pub enabled: bool,
    pub max_ply: i32,
    pub endgame_tb: bool,
}

impl MateModeConfig {
    /// Same values as an unset environment.
    pub const DEFAULT: MateModeConfig = MateModeConfig {
        enabled: false,
        max_ply: 9,
        endgame_tb: true,
    };

    pub fn from_env() -> Self {
        Self {
            enabled: match std::env::var("V4_MATE_MODE") {
                Ok(v) => matches!(
                    v.trim().to_ascii_lowercase().as_str(),
                    "1" | "true" | "yes" | "on"
                ),
                Err(_) => false,
            },
            max_ply: env_int("V4_MATE_MODE_MAX_PLY", 9).clamp(5, 13),
            endgame_tb: env_int("V4_ENDGAME_TB_MATE_MODE", 1) != 0,
        }
    }
}

impl Default for MateModeConfig {
    fn default() -> Self {
        Self::DEFAULT
    }
}

fn env_int(name: &str, default: i32) -> i32 {
    std::env::var(name)
        .ok()
        .and_then(|v| v.trim().parse().ok())
        .unwrap_or(default)
}

fn gives_check(pos: &Position, mv: Move) -> bool {
    let mut p = pos.clone();
    let u = p.push(mv);
    let ok = p.in_check(Some(p.side));
    p.pop(u);
    ok
}

fn mate_mode_budget_s(time_limit_s: Option<f64>) -> f64 {
    match time_limit_s {
        None => 0.30,
        Some(t) if t <= 0.0 => 0.0,
        Some(t) => (t * 0.35).clamp(0.10, 2.5),
    }
}

fn piece_count(pos: &Position) -> i32 {
    pos.board.iter().filter(|p| **p >= 0).count() as i32
}

/// K+P vs heavy piece: capture into ≤5 pieces with winning TB.
pub fn endgame_tb_mate_mode_bestmove(pos: &Position, cfg: &MateModeConfig) -> Option<Move> {
    if !cfg.endgame_tb {
        return None;
    }
    let maxp = syzygy_345::max_syzygy_pieces() as i32;
    let cur = piece_count(pos);
    if cur <= maxp || cur > maxp + 3 {
        return None;
    }

    let us = pos.side;
    let (our_lo, our_hi, opp_lo, opp_hi) = if us == WHITE {
        (0, 6, 6, 12)
    } else {
        (6, 12, 0, 6)
    };

    let mut have_heavy = false;
    let mut opp_only_kp = true;
    let mut opp_has_pawn = false;
    for &p in &pos.board {
        if p < 0 {
            continue;
        }
        if (our_lo..our_hi).contains(&p) {
            if p % 6 == 3 || p % 6 == 4 {
                have_heavy = true;
            }
        } else if (opp_lo..opp_hi).contains(&p) {
            let t = p % 6;
            if t == 0 {
                opp_has_pawn = true;
            } else if t != 5 {
                opp_only_kp = false;
                break;
            }
        }
    }
    if !have_heavy || !opp_only_kp || !opp_has_pawn {
        return None;
    }

    let mut best: Option<Move> = None;
    let mut best_key: Option<(i32, i32, i32, i32, String)> = None;

    for mv in pos.legal_moves() {
        let cap_pawn = if is_capture(pos, mv) {
            if mv.is_ep {
                1
            } else {
                let tgt = pos.board[mv.to_sq as usize];
                if tgt >= 0 && (opp_lo..opp_hi).contains(&tgt) && tgt % 6 == 0 {
                    1
                } else {
                    0
                }
            }
        } else {
            0
        };

        let mut p = pos.clone();
        let u = p.push(mv);
        let n_after = piece_count(&p);
        if n_after > maxp {
            p.pop(u);
            continue;
        }
        let inf = syzygy_345::probe_info(&p.to_fen());
        p.pop(u);
        let Some(inf) = inf else { continue };
        let opp_wdl = inf.wdl;
        let our_wdl = -opp_wdl;
        if our_wdl <= 0 {
            continue;
        }
        let mover = pos.board[mv.to_sq as usize];
        let king_move = if mover >= 0 && mover % 6 == 5 {
            1
        } else {
            0
        };
        let key = (our_wdl, cap_pawn, king_move, -n_after, mv.uci());
        if best_key.as_ref().is_none_or(|bk| key > *bk) {
            best_key = Some(key);
            best = Some(mv);
        }
    }
    best
}

pub fn mate_mode_bestmove(
    pos: &Position,
    time_limit_s: Option<f64>,
    repetition_base: Option<&HashMap<u64, i32>>,
    cfg: &MateModeConfig,
) -> Option<Move> {
    if !cfg.enabled {
        return None;
    }
    let budget = mate_mode_budget_s(time_limit_s);
    if budget <= 0.0 {
        return None;
    }
    let max_ply = cfg.max_ply.clamp(5, 13);
    let deadline = Instant::now() + std::time::Duration::from_secs_f64(budget);
    let mut rep = repetition_base
        .map(|m| m.clone())
        .unwrap_or_else(|| {
            let mut m = HashMap::new();
            m.insert(pos.key, 1);
            m
        });
    let mut memo: HashMap<(u64, i32, u8), bool> = HashMap::new();

    fn mate_in(
        pos: &mut Position,
        ply_left: i32,
        rep: &mut HashMap<u64, i32>,
        memo: &mut HashMap<(u64, i32, u8), bool>,
        deadline: Instant,
    ) -> bool {
        if Instant::now() >= deadline || search_cancelled() {
            return false;
        }
        if ply_left <= 0 || pos.halfmove >= 100 {
            return false;
        }
        if rep.get(&pos.key).copied().unwrap_or(0) >= 3 {
            return false;
        }
        let mkey = (pos.key, ply_left, pos.side);
        if let Some(&hit) = memo.get(&mkey) {
            return hit;
        }

        let moves = pos.legal_moves();
        if moves.is_empty() {
            memo.insert(mkey, false);
            return false;
        }

        let mut checks = Vec::new();
        let mut caps = Vec::new();
        let mut pawn_moves = Vec::new();
        let mut qn_moves = Vec::new();
        let mut other_quiet = Vec::new();
        for m in moves {
            if is_capture(pos, m) {
                caps.push(m);
            } else if pos.board[m.from_sq as usize] >= 0 && pos.board[m.from_sq as usize] % 6 == 0 {
                pawn_moves.push(m);
            } else if pos.board[m.from_sq as usize] >= 0
                && [1, 4].contains(&(pos.board[m.from_sq as usize] % 6))
            {
                qn_moves.push(m);
            } else if gives_check(pos, m) {
                checks.push(m);
            } else {
                other_quiet.push(m);
            }
        }

        let mut ordered = Vec::new();
        let mut seen = std::collections::HashSet::new();
        for m in checks
            .into_iter()
            .chain(caps.into_iter().take(12))
            .chain(qn_moves.into_iter().take(18))
            .chain(pawn_moves.into_iter().take(14))
            .chain(other_quiet.into_iter().take(10))
        {
            let uci = m.uci();
            if seen.insert(uci) {
                ordered.push(m);
            }
        }

        for mv in ordered.into_iter().take(22) {
            let u1 = pos.push(mv);
            *rep.entry(pos.key).or_insert(0) += 1;
            let replies = pos.legal_moves();
            let n_replies = replies.len();
            let mut ok = false;
            if n_replies == 0 && pos.in_check(Some(pos.side)) {
                ok = true;
            } else if ply_left - 1 > 0 {
                ok = n_replies > 0;
                for r in replies {
                    let u2 = pos.push(r);
                    *rep.entry(pos.key).or_insert(0) += 1;
                    if !mate_in(pos, ply_left - 2, rep, memo, deadline) {
                        ok = false;
                    }
                    *rep.entry(pos.key).or_insert(0) -= 1;
                    if rep.get(&pos.key) == Some(&0) {
                        rep.remove(&pos.key);
                    }
                    pos.pop(u2);
                    if !ok {
                        break;
                    }
                }
            }
            *rep.entry(pos.key).or_insert(0) -= 1;
            if rep.get(&pos.key) == Some(&0) {
                rep.remove(&pos.key);
            }
            pos.pop(u1);
            if ok {
                memo.insert(mkey, true);
                return true;
            }
        }
        memo.insert(mkey, false);
        false
    }

    let root_moves = pos.legal_moves();
    if root_moves.is_empty() {
        return None;
    }

    let mut ordered: Vec<(i32, Move)> = root_moves
        .into_iter()
        .map(|m| {
            let mut s = 0i32;
            if is_capture(pos, m) {
                s += 1_000_000 + see(pos, m);
            }
            if gives_check(pos, m) {
                s += 800_000;
            }
            let p = pos.board[m.from_sq as usize];
            if p >= 0 && [1, 4].contains(&(p % 6)) && !is_capture(pos, m) {
                s += 120_000;
            }
            (s, m)
        })
        .collect();
    ordered.sort_by(|a, b| b.0.cmp(&a.0));

    let mut pos = pos.clone();
    for (_, mv) in ordered {
        if Instant::now() >= deadline || search_cancelled() {
            return None;
        }
        let u1 = pos.push(mv);
        *rep.entry(pos.key).or_insert(0) += 1;
        let found = mate_in(&mut pos, max_ply, &mut rep, &mut memo, deadline);
        *rep.entry(pos.key).or_insert(0) -= 1;
        if rep.get(&pos.key) == Some(&0) {
            rep.remove(&pos.key);
        }
        pos.pop(u1);
        if found {
            return Some(mv);
        }
    }
    None
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::engine::agents_v4::set_search_cancel;
    use std::sync::atomic::AtomicBool;
    use std::sync::Arc;

    #[test]
    fn cancel_flag_stops_mate_mode() {
        // AC-07: the cancel flag reaches the mate prover.
        let pos = Position::from_fen(
            "r1bqkb1r/pppp1ppp/2n2n2/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 10",
        )
        .unwrap();
        let cfg = MateModeConfig {
            enabled: true,
            max_ply: 13,
            endgame_tb: false,
        };
        set_search_cancel(Some(Arc::new(AtomicBool::new(true))));
        let t = Instant::now();
        let got = mate_mode_bestmove(&pos, Some(60.0), None, &cfg);
        set_search_cancel(None);
        assert!(got.is_none());
        assert!(t.elapsed().as_millis() < 100, "took {:?}", t.elapsed());
    }

    #[test]
    fn default_config_ignores_environment() {
        assert_eq!(MateModeConfig::default(), MateModeConfig::DEFAULT);
        assert!(!MateModeConfig::DEFAULT.enabled);
    }
}
