//! Minimax search agent (mirrors engine/agents_v4.py).

use std::cell::{Cell, RefCell};
use std::collections::HashMap;
use std::io::Write;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;
use std::time::{Duration, Instant};

thread_local! {
    static SEARCH_CANCEL: RefCell<Option<Arc<AtomicBool>>> = const { RefCell::new(None) };
    static TUNABLES: Cell<Tunables> = const { Cell::new(Tunables::PHONE) };
}

#[cfg(test)]
pub(crate) fn set_search_cancel(cancel: Option<Arc<AtomicBool>>) {
    SEARCH_CANCEL.with(|c| *c.borrow_mut() = cancel);
}

pub(crate) fn search_cancelled() -> bool {
    SEARCH_CANCEL.with(|c| {
        c.borrow()
            .as_ref()
            .is_some_and(|a| a.load(Ordering::Relaxed))
    })
}

/// Search switches that used to be read from `V4_*` environment variables at every node.
/// The desktop `Agent::choose_move`/`ponder` path reads them once per search (`from_env`);
/// `choose_move_cancellable` (the phone path) uses `PHONE`: no environment reads, no stdout.
#[derive(Clone, Copy, Debug)]
struct Tunables {
    pvs: bool,
    null_move: bool,
    razoring: bool,
    futility: bool,
    iid: bool,
    upcoming_rep: bool,
    move_overhead_ms: i32,
    search_info: bool,
    uci_info: bool,
    mate: mate_mode::MateModeConfig,
}

impl Tunables {
    /// Same values as an unset environment, with all output off.
    const PHONE: Tunables = Tunables {
        pvs: true,
        null_move: true,
        razoring: true,
        futility: true,
        iid: true,
        upcoming_rep: true,
        move_overhead_ms: 120,
        search_info: false,
        uci_info: false,
        mate: mate_mode::MateModeConfig::DEFAULT,
    };

    fn from_env() -> Self {
        Self {
            pvs: env_int("V4_PVS", 1) != 0,
            null_move: env_int("V4_NULL_MOVE", 1) != 0,
            razoring: env_int("V4_RAZORING", 1) != 0,
            futility: env_int("V4_FUTILITY", 1) != 0,
            iid: env_int("V4_IID", 1) != 0,
            upcoming_rep: env_int("V4_UPCOMING_REP_EN", 1) != 0,
            move_overhead_ms: env_int("V4_MOVE_OVERHEAD_MS", 120),
            search_info: std::env::var("V4_SEARCH_INFO")
                .map(|v| {
                    let v = v.trim().to_ascii_lowercase();
                    matches!(v.as_str(), "1" | "true" | "yes" | "on")
                })
                .unwrap_or(false),
            uci_info: true,
            mate: mate_mode::MateModeConfig::from_env(),
        }
    }
}

#[inline]
fn tun() -> Tunables {
    TUNABLES.with(|t| t.get())
}

/// Sets the cancel flag and tunables for one search on this thread; restores them on drop
/// (also when the search panics, so a later search on the same thread starts clean).
struct SearchScope {
    prev_cancel: Option<Arc<AtomicBool>>,
    prev_tun: Tunables,
}

impl SearchScope {
    fn enter(cancel: Option<Arc<AtomicBool>>, tunables: Tunables) -> Self {
        let prev_cancel = SEARCH_CANCEL.with(|c| c.replace(cancel));
        let prev_tun = TUNABLES.with(|t| t.replace(tunables));
        Self {
            prev_cancel,
            prev_tun,
        }
    }
}

impl Drop for SearchScope {
    fn drop(&mut self) {
        let c = self.prev_cancel.take();
        SEARCH_CANCEL.with(|s| *s.borrow_mut() = c);
        TUNABLES.with(|t| t.set(self.prev_tun));
    }
}

use rand::rngs::StdRng;
use rand::seq::SliceRandom;
use rand::{Rng, SeedableRng};

use crate::data::opening_book_v4::pick_book_move;
use crate::engine::bitboard::{file_of, rank_of};
use crate::engine::evaluation::{evaluate, PIECE_VALUE};
use crate::engine::experience_book;
use crate::engine::level_policy;
use crate::engine::position::{Move, Position, WHITE};
use crate::engine::timeman::{self, SearchTime};
use crate::engine::see::{is_capture, see};
use crate::engine::sf_nnue_bridge;
use crate::engine::mate_mode;
use crate::engine::syzygy_345;
use crate::engine::tt::{TranspositionTable, TT_EXACT, TT_LOWER, TT_UPPER};

const MAX_PLY: usize = 64;
const MATE_SCORE: i32 = 100_000;
const INF: i32 = 1_000_000_000;
/// One-ply static root: NNUE often prefers underpromos by <100cp; default to queen.
const STATIC_QUEEN_PROMO_BIAS_CP: i32 = 100;
/// Stop consulting the built-in / merged opening book after this fullmove number.
const OPENING_BOOK_MAX_FULLMOVE: u16 = 5;

fn search_info_enabled() -> bool {
    tun().search_info
}

fn emit_v4_info_line(line: &str) {
    if !search_info_enabled() {
        return;
    }
    let mut stdout = std::io::stdout().lock();
    let _ = writeln!(stdout, "info string {line}");
    let _ = stdout.flush();
}

fn uci_score_part(score: i32) -> String {
    let mate_bound = MATE_SCORE - MAX_PLY as i32;
    if score >= mate_bound {
        format!("score mate {}", (MATE_SCORE - score).max(1))
    } else if score <= -mate_bound {
        format!("score mate -{}", (MATE_SCORE + score).max(1))
    } else {
        format!("score cp {score}")
    }
}

/// Principal variation from TT best moves (for UCI `info pv`).
fn extract_pv_from_tt(pos: &Position, tt: &TranspositionTable, max_plies: usize) -> Vec<Move> {
    let mut out = Vec::new();
    let mut p = pos.clone();
    for _ in 0..max_plies {
        let (_, _, best) = tt.probe(p.key, 0, -INF, INF);
        let Some(mv) = best else {
            break;
        };
        if !p.legal_moves().iter().any(|m| m.uci() == mv.uci()) {
            break;
        }
        out.push(mv);
        p.push(mv);
    }
    out
}

/// Standard UCI info (lichess-bot `!eval` / python-chess `INFO_ALL`).
fn emit_uci_info(depth: i32, score: i32, nodes: u64, elapsed_s: f64, pv: &[Move]) {
    if !tun().uci_info {
        return;
    }
    let time_ms = (elapsed_s * 1000.0).max(0.0) as u64;
    let nps = if elapsed_s > 0.0 {
        (nodes as f64 / elapsed_s) as u64
    } else {
        0
    };
    let mut line = format!(
        "info depth {depth} {} nodes {nodes} nps {nps} time {time_ms}",
        uci_score_part(score)
    );
    if !pv.is_empty() {
        line.push_str(" pv");
        for m in pv {
            line.push(' ');
            line.push_str(&m.uci());
        }
    }
    let mut stdout = std::io::stdout().lock();
    let _ = writeln!(stdout, "{line}");
    let _ = stdout.flush();
}

fn emit_instant_uci_info(pos: &Position, mv: Move, disable_nnue: bool) {
    if !tun().uci_info {
        return;
    }
    let sc = eval_current(pos, disable_nnue);
    emit_uci_info(1, sc, 0, 0.0, std::slice::from_ref(&mv));
}

#[inline]
fn return_with_uci_info(
    pos: &Position,
    mv: Move,
    disable_nnue: bool,
    pondering: bool,
) -> Option<Move> {
    if !pondering {
        emit_instant_uci_info(pos, mv, disable_nnue);
    }
    Some(mv)
}

type MvKey = (u8, u8, i8);

/// Minimum completed iterative-deepening depth before the clock may cut search short (level 10).
const DEFAULT_MIN_SEARCH_DEPTH: i32 = 3;

#[derive(Clone, Copy, Debug)]
pub struct SkillConfig {
    pub no_opening_book: bool,
    pub no_exp_book: bool,
    pub no_syzygy: bool,
    pub shallow_one_prob: f64,
    pub second_best_prob: f64,
    pub disable_nnue: bool,
    pub quick_depth_cap: Option<i32>,
    pub always_second_best: bool,
    /// Completed ID depth required before time cuts apply; 1 = no floor (handicap levels).
    pub min_search_depth: i32,
}

impl Default for SkillConfig {
    fn default() -> Self {
        Self {
            no_opening_book: false,
            no_exp_book: false,
            no_syzygy: false,
            shallow_one_prob: 0.0,
            second_best_prob: 0.0,
            disable_nnue: false,
            quick_depth_cap: None,
            always_second_best: false,
            min_search_depth: DEFAULT_MIN_SEARCH_DEPTH,
        }
    }
}

fn skill_for_level(level: u8) -> SkillConfig {
    match level {
        10 => SkillConfig::default(),
        9 => SkillConfig {
            no_opening_book: true,
            no_exp_book: true,
            no_syzygy: true,
            min_search_depth: 1,
            ..Default::default()
        },
        8 => SkillConfig {
            shallow_one_prob: 0.50,
            min_search_depth: 1,
            ..Default::default()
        },
        7 => SkillConfig {
            second_best_prob: 0.10,
            min_search_depth: 1,
            ..Default::default()
        },
        6 => SkillConfig {
            disable_nnue: true,
            min_search_depth: 1,
            ..Default::default()
        },
        5 => SkillConfig {
            disable_nnue: true,
            quick_depth_cap: Some(3),
            min_search_depth: 1,
            ..Default::default()
        },
        4 => SkillConfig {
            quick_depth_cap: Some(3),
            min_search_depth: 1,
            ..Default::default()
        },
        3 => SkillConfig {
            always_second_best: true,
            min_search_depth: 1,
            ..Default::default()
        },
        2 => SkillConfig {
            disable_nnue: true,
            always_second_best: true,
            min_search_depth: 1,
            ..Default::default()
        },
        _ => SkillConfig::default(),
    }
}

#[derive(Debug)]
struct SearchTimeout;

fn env_int(name: &str, default: i32) -> i32 {
    std::env::var(name)
        .ok()
        .and_then(|s| s.trim().parse().ok())
        .unwrap_or(default)
}

/// Ignore the clock until iterative deepening finishes `min_d` plies.
fn search_deadline_for_depth(depth: i32, min_d: i32, deadline: Option<Instant>) -> Option<Instant> {
    if depth <= min_d {
        None
    } else {
        deadline
    }
}

/// One-ply checkmate detection — always instant, bypasses min-search-depth floor.
fn immediate_mate_move(pos: &Position) -> Option<Move> {
    let mut p = pos.clone();
    for mv in pos.legal_moves() {
        let u = p.push(mv);
        let mate = p.legal_moves().is_empty() && p.in_check(Some(p.side));
        p.pop(u);
        if mate {
            return Some(mv);
        }
    }
    None
}

fn mv_key(m: Move) -> MvKey {
    (
        m.from_sq,
        m.to_sq,
        m.promo.map(|p| p as i8).unwrap_or(-1),
    )
}

fn update_killers(killers: &mut [[Option<MvKey>; 2]; MAX_PLY], ply: usize, mv: Move) {
    let k = mv_key(mv);
    if killers[ply][0] != Some(k) {
        killers[ply][1] = killers[ply][0];
        killers[ply][0] = Some(k);
    }
}

fn past_deadline(deadline: Option<Instant>) -> bool {
    deadline.is_some_and(|dl| Instant::now() >= dl)
}

fn raise_if_time_up(deadline: Option<Instant>, nodes: u64) -> Result<(), SearchTimeout> {
    if search_cancelled() {
        return Err(SearchTimeout);
    }
    let Some(dl) = deadline else {
        return Ok(());
    };
    let now = Instant::now();
    if now >= dl {
        return Err(SearchTimeout);
    }
    let rem = dl.saturating_duration_since(now).as_secs_f64();
    let mask = if rem <= 0.05 {
        31
    } else if rem <= 0.20 {
        127
    } else if rem <= 1.0 {
        511
    } else {
        2047
    };
    if (nodes & mask) != 0 {
        return Ok(());
    }
    if now >= dl {
        Err(SearchTimeout)
    } else {
        Ok(())
    }
}

fn gives_check(pos: &Position, mv: Move) -> bool {
    let mut p = pos.clone();
    let u = p.push(mv);
    let chk = p.in_check(Some(p.side));
    p.pop(u);
    chk
}

fn piece_value_material(piece: i8) -> i32 {
    if piece < 0 {
        return 0;
    }
    PIECE_VALUE[(piece % 6) as usize]
}

fn material_balance_cp(pos: &Position) -> i32 {
    let mut w = 0i32;
    let mut b = 0i32;
    for &p in &pos.board {
        if p < 0 {
            continue;
        }
        let v = piece_value_material(p);
        if p < 6 {
            w += v;
        } else {
            b += v;
        }
    }
    let bal = w - b;
    if pos.side == WHITE {
        bal
    } else {
        -bal
    }
}

fn value_draw(nodes: u64) -> i32 {
    -1 + (nodes & 2) as i32
}

fn upcoming_repetition(
    pos: &Position,
    key_hist: &[u64],
    ply: usize,
    rep: &HashMap<u64, i32>,
) -> bool {
    let end = (pos.halfmove as usize).min(key_hist.len().saturating_sub(1));
    if end < 3 {
        return false;
    }
    let cur = pos.key;
    let mut p = pos.clone();
    for m in pos.legal_moves() {
        let u = p.push(m);
        let nxt = rep.get(&p.key).copied().unwrap_or(0) + 1;
        p.pop(u);
        if nxt >= 3 {
            return true;
        }
    }
    let n = key_hist.len();
    let mut i = 3usize;
    while i <= end {
        let idx = n - 1 - i;
        if key_hist[idx] == cur {
            if ply > i {
                return true;
            }
            if rep.get(&cur).copied().unwrap_or(0) >= 2 {
                return true;
            }
        }
        i += 2;
    }
    false
}

/// Playing `mv` visits a position that already occurred twice in the game (3rd occurrence).
fn root_move_third_occurrence(pos: &Position, mv: Move, game_rep: &HashMap<u64, i32>) -> bool {
    let mut p = pos.clone();
    let u = p.push(mv);
    let key = p.key;
    p.pop(u);
    game_rep.get(&key).copied().unwrap_or(0) >= 2
}

/// After `mv`, opponent can claim repetition soon (Stockfish `upcoming_repetition` at root).
fn root_move_upcoming_repetition(
    pos: &Position,
    mv: Move,
    game_rep: &HashMap<u64, i32>,
    key_hist: &[u64],
) -> bool {
    let mut p = pos.clone();
    let u = p.push(mv);
    let mut rep = game_rep.clone();
    *rep.entry(p.key).or_insert(0) += 1;
    let mut kh = key_hist.to_vec();
    kh.push(p.key);
    let draws = upcoming_repetition(&p, &kh, 0, &rep);
    p.pop(u);
    draws
}

fn clearly_winning(pos: &Position, disable_nnue: bool) -> bool {
    if material_balance_cp(pos) >= 200 {
        return true;
    }
    eval_current(pos, disable_nnue) >= 120
}

fn filter_repetition_draw_moves(
    pos: &Position,
    moves: Vec<Move>,
    game_rep: &HashMap<u64, i32>,
    key_hist: &[u64],
    disable_nnue: bool,
) -> Vec<Move> {
    if !clearly_winning(pos, disable_nnue) {
        return moves;
    }
    let all = moves;
    let safe: Vec<Move> = all
        .iter()
        .copied()
        .filter(|&m| {
            !root_move_third_occurrence(pos, m, game_rep)
                && !root_move_upcoming_repetition(pos, m, game_rep, key_hist)
        })
        .collect();
    if safe.is_empty() {
        return all;
    }
    safe
}

fn static_root_promo_bias(mv: Move) -> i32 {
    if mv.promo == Some(4) {
        STATIC_QUEEN_PROMO_BIAS_CP
    } else {
        0
    }
}

fn pick_best_static_among(
    pos: &Position,
    moves: &[Move],
    disable_nnue: bool,
    time_limit_s: Option<f64>,
) -> Move {
    let mut best = moves[0];
    let mut best_sc = -INF;
    let mut p = pos.clone();
    for &mv in moves {
        let defl = pawn_deflection_bonus(pos, mv, 4);
        let tb_simpl = tb_simplify_bonus(pos, mv, time_limit_s);
        let qtrade = queen_trade_bonus(pos, mv);
        let u = p.push(mv);
        let mut sc = -eval_current(&p, disable_nnue);
        sc += defl / 3000;
        sc += tb_simpl / 6000;
        sc += qtrade / 6000;
        sc += static_root_promo_bias(mv);
        p.pop(u);
        if sc > best_sc {
            best_sc = sc;
            best = mv;
        }
    }
    best
}

fn king_comfort_safe(pos: &Position) -> bool {
    if pos.in_check(Some(pos.side)) {
        return false;
    }
    let ksq = pos.king_sq(pos.side);
    let f = file_of(ksq);
    let r = rank_of(ksq);
    if pos.side == WHITE {
        r == 0 && (f <= 2 || f >= 5)
    } else {
        r == 7 && (f <= 2 || f >= 5)
    }
}

fn piece_count_including_kings(pos: &Position) -> i32 {
    pos.board.iter().filter(|&&p| p >= 0).count() as i32
}

fn side_material_counts(pos: &Position, side: u8) -> (i32, i32, i32, i32, i32) {
    let (lo, hi) = if side == WHITE { (0, 6) } else { (6, 12) };
    let mut pawns = 0;
    let mut knights = 0;
    let mut bishops = 0;
    let mut rooks = 0;
    let mut queens = 0;
    for &p in &pos.board {
        if p < lo || p >= hi {
            continue;
        }
        match p % 6 {
            0 => pawns += 1,
            1 => knights += 1,
            2 => bishops += 1,
            3 => rooks += 1,
            4 => queens += 1,
            _ => {}
        }
    }
    (pawns, knights, bishops, rooks, queens)
}

fn has_basic_mating_material(pos: &Position, side: u8) -> bool {
    let (pawns, n, b, r, q) = side_material_counts(pos, side);
    if q >= 1 || r >= 1 {
        return true;
    }
    if b >= 2 {
        return true;
    }
    if b >= 1 && n >= 1 {
        return true;
    }
    if b + n >= 3 {
        return true;
    }
    pawns >= 1 && (b + n) >= 1
}

fn tb_simplify_bonus(pos: &Position, mv: Move, time_limit_s: Option<f64>) -> i32 {
    if !is_capture(pos, mv) || mv.is_ep {
        return 0;
    }
    if material_balance_cp(pos) < 450 {
        return 0;
    }
    if !king_comfort_safe(pos) {
        return 0;
    }
    let before = piece_count_including_kings(pos);
    if before <= 5 {
        return 0;
    }
    let mut p = pos.clone();
    let u = p.push(mv);
    let after = piece_count_including_kings(&p);
    if after > 5 {
        p.pop(u);
        return 0;
    }
    let mover = 1 - p.side;
    if !has_basic_mating_material(&p, mover) {
        p.pop(u);
        return 0;
    }
    p.pop(u);
    let drop = before - after;
    let mut bonus = 250_000 + drop * 90_000;
    if time_limit_s.is_some_and(|t| t <= 0.20) {
        bonus += 200_000;
    }
    bonus
}

fn queen_trade_bonus(pos: &Position, mv: Move) -> i32 {
    if !is_capture(pos, mv) || mv.is_ep {
        return 0;
    }
    let cap = pos.board[mv.to_sq as usize];
    let att = pos.board[mv.from_sq as usize];
    if cap < 0 || att < 0 {
        return 0;
    }
    if cap % 6 != 4 || att % 6 != 4 {
        return 0;
    }
    if material_balance_cp(pos) < 200 {
        return 0;
    }
    if !king_comfort_safe(pos) {
        return 0;
    }
    if see(pos, mv) < 0 {
        return 0;
    }
    220_000
}

fn simplify_bonus(pos: &Position, mv: Move) -> i32 {
    if material_balance_cp(pos) < 600 {
        return 0;
    }
    if !king_comfort_safe(pos) {
        return 0;
    }
    if !is_capture(pos, mv) || mv.is_ep {
        return 0;
    }
    let cap = pos.board[mv.to_sq as usize];
    let att = pos.board[mv.from_sq as usize];
    if cap < 0 || att < 0 {
        return 0;
    }
    let cap_v = piece_value_material(cap);
    let att_v = piece_value_material(att);
    if cap_v < 200 || att_v < 200 || cap_v < att_v {
        return 0;
    }
    let mut bonus = 20_000;
    if cap_v >= 900 {
        bonus += 40_000;
    } else if cap_v >= 500 {
        bonus += 25_000;
    } else {
        bonus += 10_000;
    }
    let s = see(pos, mv);
    if s > 0 {
        bonus += (30_000).min(s * 50);
    }
    bonus
}

fn trade_offer_bonus(pos: &Position, mv: Move) -> i32 {
    if material_balance_cp(pos) < 600 {
        return 0;
    }
    if !king_comfort_safe(pos) {
        return 0;
    }
    if is_capture(pos, mv) || mv.is_ep || mv.is_castle || mv.promo.is_some() {
        return 0;
    }
    let moved = pos.board[mv.from_sq as usize];
    if moved < 0 {
        return 0;
    }
    let moved_v = piece_value_material(moved);
    if moved_v < 200 {
        return 0;
    }

    let mut p = pos.clone();
    let u1 = p.push(mv);
    let replies: Vec<Move> = p
        .legal_captures()
        .into_iter()
        .filter(|r| r.to_sq == mv.to_sq)
        .collect();
    if replies.is_empty() {
        p.pop(u1);
        return 0;
    }

    let mut best = 0;
    for r in replies {
        let capper = p.board[r.from_sq as usize];
        if capper < 0 {
            continue;
        }
        let capper_v = piece_value_material(capper);
        if capper_v + 50 < moved_v {
            continue;
        }
        let u2 = p.push(r);
        let recaps: Vec<Move> = p
            .legal_captures()
            .into_iter()
            .filter(|c| c.to_sq == mv.to_sq)
            .collect();
        if recaps.is_empty() {
            p.pop(u2);
            continue;
        }
        let mut best_see = -INF;
        for c in recaps {
            let s = see(&p, c);
            if s > best_see {
                best_see = s;
            }
        }
        p.pop(u2);
        if best_see >= -50 {
            let mut b = 12_000;
            if capper_v >= 900 {
                b += 35_000;
            } else if capper_v >= 500 {
                b += 20_000;
            } else {
                b += 8_000;
            }
            b += (15_000).min((best_see.max(0)) * 40);
            if b > best {
                best = b;
            }
        }
    }
    p.pop(u1);
    best
}

fn pawn_storm_bonus(pos: &Position, mv: Move, depth: i32) -> i32 {
    if depth < 2 || mv.promo.is_some() || mv.is_castle || mv.is_ep {
        return 0;
    }
    let piece = pos.board[mv.from_sq as usize];
    if piece < 0 || piece % 6 != 0 {
        return 0;
    }
    if pos.board[mv.to_sq as usize] >= 0 {
        return 0;
    }
    let ksq = pos.king_sq(1 - pos.side);
    let df = (file_of(mv.to_sq) as i32 - file_of(ksq) as i32).unsigned_abs();
    let dr = (rank_of(mv.to_sq) as i32 - rank_of(ksq) as i32).unsigned_abs();
    let d = df + dr;
    if d <= 1 {
        650_000
    } else if d == 2 {
        350_000
    } else {
        0
    }
}

fn pawn_deflection_bonus(pos: &Position, mv: Move, depth: i32) -> i32 {
    if depth < 3 || mv.promo.is_some() || mv.is_castle || mv.is_ep {
        return 0;
    }
    let piece = pos.board[mv.from_sq as usize];
    if piece < 0 || piece % 6 != 0 {
        return 0;
    }
    if pos.board[mv.to_sq as usize] >= 0 {
        return 0;
    }
    let f = file_of(mv.to_sq);
    let r = rank_of(mv.to_sq);
    if !(2..=5).contains(&f) {
        return 0;
    }
    if pos.side == WHITE {
        if r < 4 {
            return 0;
        }
    } else if r > 3 {
        return 0;
    }

    let mut p = pos.clone();
    let u1 = p.push(mv);
    let mut replies: Vec<Move> = p
        .legal_captures()
        .into_iter()
        .filter(|r| r.to_sq == mv.to_sq)
        .collect();
    replies.retain(|r| {
        let cap_piece = p.board[r.from_sq as usize];
        cap_piece >= 0 && cap_piece % 6 == 0
    });
    if replies.is_empty() {
        p.pop(u1);
        return 0;
    }

    let mut best_see = 0;
    for r in replies {
        let u2 = p.push(r);
        for c in p.legal_captures() {
            let cp = p.board[c.from_sq as usize];
            if cp >= 0 && cp % 6 == 5 {
                continue;
            }
            let s = see(&p, c);
            if s > best_see {
                best_see = s;
            }
        }
        p.pop(u2);
    }
    p.pop(u1);

    if best_see >= 150 {
        let bs = best_see.min(1200);
        300_000 + bs * 300
    } else {
        0
    }
}

fn eval_current(pos: &Position, disable_nnue: bool) -> i32 {
    let baseline = evaluate(pos);
    let w = sf_nnue_bridge::eval_white_cp_for_pos(
        pos.key,
        &pos.to_fen(),
        baseline,
        disable_nnue,
    );
    let mut s = if pos.side == WHITE { w } else { -w };
    s -= s * pos.halfmove as i32 / 199;
    s
}

fn order_score(
    pos: &Position,
    m: Move,
    tt_uci: Option<&str>,
    killers: &[[Option<MvKey>; 2]; MAX_PLY],
    history: &HashMap<MvKey, i32>,
    ply: usize,
    depth: i32,
    time_limit_s: Option<f64>,
) -> i32 {
    let k = mv_key(m);
    if tt_uci.is_some_and(|u| m.uci() == u) {
        return 10_000_000;
    }
    if is_capture(pos, m) {
        return 5_000_000
            + see(pos, m)
            + simplify_bonus(pos, m)
            + tb_simplify_bonus(pos, m, time_limit_s)
            + queen_trade_bonus(pos, m);
    }
    if ply < MAX_PLY && depth >= 2 && gives_check(pos, m) {
        return 4_800_000;
    }
    if ply < MAX_PLY {
        let b = pawn_storm_bonus(pos, m, depth);
        if b != 0 {
            return 4_200_000 + b;
        }
    }
    if ply < MAX_PLY {
        let b = pawn_deflection_bonus(pos, m, depth);
        if b != 0 {
            return 4_900_000 + b.min(95_000);
        }
    }
    if ply < MAX_PLY {
        let b = trade_offer_bonus(pos, m);
        if b != 0 {
            return 4_150_000 + b.min(90_000);
        }
    }
    if ply < MAX_PLY {
        if killers[ply][0] == Some(k) {
            return 4_000_000;
        }
        if killers[ply][1] == Some(k) {
            return 3_900_000;
        }
    }
    *history.get(&k).unwrap_or(&0)
}

fn sf_pvs_enabled() -> bool {
    tun().pvs
}

fn sf_null_move_enabled() -> bool {
    tun().null_move
}

fn sf_razoring_enabled() -> bool {
    tun().razoring
}

fn sf_futility_enabled() -> bool {
    tun().futility
}

fn sf_iid_enabled() -> bool {
    tun().iid
}

fn futility_margin(depth: i32) -> i32 {
    80 + 55 * depth
}

fn rep_decrement(rep: &mut HashMap<u64, i32>, key: u64) {
    if let Some(cnt) = rep.get_mut(&key) {
        *cnt -= 1;
        if *cnt <= 0 {
            rep.remove(&key);
        }
    }
}

fn search_child(
    pos: &mut Position,
    depth: i32,
    alpha: i32,
    beta: i32,
    nodes: &mut u64,
    tt: &TranspositionTable,
    killers: &mut [[Option<MvKey>; 2]; MAX_PLY],
    history: &mut HashMap<MvKey, i32>,
    rep: &mut HashMap<u64, i32>,
    key_hist: &mut Vec<u64>,
    ply: usize,
    deadline: Option<Instant>,
    pv: bool,
    disable_nnue: bool,
    time_limit_s: Option<f64>,
) -> Result<i32, SearchTimeout> {
    let s = alpha_beta(
        pos,
        depth,
        alpha,
        beta,
        nodes,
        tt,
        killers,
        history,
        rep,
        key_hist,
        ply,
        deadline,
        pv,
        disable_nnue,
        time_limit_s,
    )?;
    Ok(-s)
}

fn alpha_beta(
    pos: &mut Position,
    depth: i32,
    mut alpha: i32,
    beta: i32,
    nodes: &mut u64,
    tt: &TranspositionTable,
    killers: &mut [[Option<MvKey>; 2]; MAX_PLY],
    history: &mut HashMap<MvKey, i32>,
    rep: &mut HashMap<u64, i32>,
    key_hist: &mut Vec<u64>,
    ply: usize,
    deadline: Option<Instant>,
    pv: bool,
    disable_nnue: bool,
    time_limit_s: Option<f64>,
) -> Result<i32, SearchTimeout> {
    *nodes += 1;
    raise_if_time_up(deadline, *nodes)?;

    if pos.halfmove >= 100 {
        return Ok(value_draw(*nodes));
    }
    if rep.get(&pos.key).copied().unwrap_or(0) >= 3 {
        return Ok(value_draw(*nodes));
    }

    if ply > 0
        && !pv
        && alpha < 0
        && tun().upcoming_rep
        && upcoming_repetition(pos, key_hist, ply, rep)
    {
        let ds = value_draw(*nodes);
        if alpha < ds {
            alpha = ds;
            if alpha >= beta {
                return Ok(alpha);
            }
        }
    }

    let mut moves = pos.legal_moves();
    if ply == 0 {
        moves = filter_opening_quiet_king_walks(pos, moves);
    }
    if moves.is_empty() {
        if pos.in_check(Some(pos.side)) {
            return Ok(-(MATE_SCORE - ply as i32));
        }
        return Ok(0);
    }

    if depth <= 0 {
        return quiescence(
            pos,
            alpha,
            beta,
            nodes,
            rep,
            key_hist,
            ply,
            deadline,
            disable_nnue,
            8,
            4,
        );
    }

    let key = pos.key;
    let (hit, tt_score, mut tt_best) = tt.probe(key, depth, alpha, beta);
    if hit {
        return Ok(tt_score);
    }

    let in_chk = pos.in_check(Some(pos.side));
    let static_eval = if !in_chk {
        eval_current(pos, disable_nnue)
    } else {
        -INF
    };

    // Razoring: very bad static eval -> skip main search.
    if sf_razoring_enabled() && !pv && !in_chk && depth <= 3 {
        let razor_margin = 300 + 100 * depth * depth;
        if static_eval < alpha - razor_margin {
            return quiescence(
                pos,
                alpha,
                beta,
                nodes,
                rep,
                key_hist,
                ply,
                deadline,
                disable_nnue,
                8,
                4,
            );
        }
    }

    // Parent futility: static eval already above beta window.
    if sf_futility_enabled() && !pv && !in_chk && depth <= 6 && static_eval - futility_margin(depth) >= beta {
        return Ok((2 * beta + static_eval) / 3);
    }

    // Null move pruning (cut nodes only).
    if sf_null_move_enabled()
        && !pv
        && !in_chk
        && depth >= 3
        && pos.non_pawn_material(pos.side) > 0
        && static_eval >= beta - 18 * depth + 200
    {
        let r = (3 + depth / 4).min(6);
        let null_depth = (depth - r).max(1);
        let mut rep_null = rep.clone();
        let mut key_hist_null = key_hist.clone();
        let pos_snap = pos.clone();
        let nu = pos.push_null();
        let null_score = search_child(
            pos,
            null_depth,
            -beta,
            -beta + 1,
            nodes,
            tt,
            killers,
            history,
            &mut rep_null,
            &mut key_hist_null,
            ply + 1,
            deadline,
            false,
            disable_nnue,
            time_limit_s,
        );
        *pos = pos_snap;
        let _ = nu;
        if let Ok(ns) = null_score {
            if ns >= beta && ns < MATE_SCORE - MAX_PLY as i32 {
                return Ok(ns);
            }
        }
    }

    let mut depth = depth;

    // Internal iterative deepening when no TT move at PV nodes.
    if sf_iid_enabled() && pv && depth >= 6 && tt_best.is_none() && !in_chk {
        let iid_depth = depth - 3;
        let rep_save = rep.clone();
        let key_hist_save = key_hist.clone();
        let _ = alpha_beta(
            pos,
            iid_depth,
            alpha,
            beta,
            nodes,
            tt,
            killers,
            history,
            rep,
            key_hist,
            ply,
            deadline,
            true,
            disable_nnue,
            time_limit_s,
        );
        *rep = rep_save;
        *key_hist = key_hist_save;
        let (_, _, b) = tt.probe(key, 0, -INF, INF);
        if b.is_some() {
            tt_best = b;
        }
    } else if ply > 1 && !pv && tt_best.is_none() && depth >= 4 {
        depth -= 1;
    }

    let tt_uci = tt_best.map(|m| m.uci());
    moves.sort_by(|&a, &b| {
        let sa = order_score(
            pos,
            a,
            tt_uci.as_deref(),
            killers,
            history,
            ply,
            depth,
            time_limit_s,
        );
        let sb = order_score(
            pos,
            b,
            tt_uci.as_deref(),
            killers,
            history,
            ply,
            depth,
            time_limit_s,
        );
        sb.cmp(&sa)
    });

    let orig_alpha = alpha;
    let mut best: Option<Move> = None;

    for (i, mv) in moves.iter().copied().enumerate() {
        let storm = pawn_storm_bonus(pos, mv, depth);
        let defl = pawn_deflection_bonus(pos, mv, depth);
        let cap = is_capture(pos, mv);
        let chk_ext = gives_check(pos, mv);

        if sf_futility_enabled()
            && i > 0
            && !in_chk
            && depth <= 2
            && !cap
            && storm == 0
            && defl == 0
            && !chk_ext
        {
            let fut = static_eval + futility_margin(depth - 1);
            if fut <= alpha {
                continue;
            }
        }

        let u = pos.push(mv);
        let child_key = pos.key;
        *rep.entry(child_key).or_insert(0) += 1;
        key_hist.push(child_key);

        let mut ext = if pos.in_check(Some(pos.side)) { 1 } else { 0 };
        if storm != 0 && depth >= 3 && !cap {
            ext += 1;
        }
        if defl != 0 && depth >= 3 && !cap {
            ext += 1;
        }

        let mut new_depth = depth - 1 + ext;
        if ply > 1
            && !pv
            && depth >= 3
            && i >= 4
            && !cap
            && storm == 0
            && defl == 0
        {
            new_depth = (new_depth - 1).max(0);
        }

        let child_pv = pv && i == 0;
        let score = if sf_pvs_enabled() && i > 0 {
            let mut s = search_child(
                pos,
                new_depth,
                -alpha - 1,
                -alpha,
                nodes,
                tt,
                killers,
                history,
                rep,
                key_hist,
                ply + 1,
                deadline,
                false,
                disable_nnue,
                time_limit_s,
            );
            if let Ok(mut sc) = s {
                if sc > alpha && sc < beta {
                    s = search_child(
                        pos,
                        new_depth,
                        -beta,
                        -alpha,
                        nodes,
                        tt,
                        killers,
                        history,
                        rep,
                        key_hist,
                        ply + 1,
                        deadline,
                        false,
                        disable_nnue,
                        time_limit_s,
                    );
                    if let Ok(sc2) = s {
                        sc = sc2;
                    }
                }
                Ok(sc)
            } else {
                s
            }
        } else {
            search_child(
                pos,
                new_depth,
                -beta,
                -alpha,
                nodes,
                tt,
                killers,
                history,
                rep,
                key_hist,
                ply + 1,
                deadline,
                child_pv,
                disable_nnue,
                time_limit_s,
            )
        };

        let score = match score {
            Ok(s) => s,
            Err(e) => {
                key_hist.pop();
                rep_decrement(rep, child_key);
                pos.pop(u);
                debug_assert_eq!(pos.key, key);
                return Err(e);
            }
        };

        key_hist.pop();
        rep_decrement(rep, child_key);
        pos.pop(u);
        debug_assert_eq!(pos.key, key);
        if score >= beta {
            if !cap && ply < MAX_PLY {
                update_killers(killers, ply, mv);
                let k = mv_key(mv);
                *history.entry(k).or_insert(0) += depth * depth;
            }
            tt.store(key, depth, beta, TT_LOWER, Some(mv));
            return Ok(beta);
        }
        if score > alpha {
            alpha = score;
            best = Some(mv);
        }
    }

    let flag = if alpha > orig_alpha { TT_EXACT } else { TT_UPPER };
    tt.store(key, depth, alpha, flag, best);
    Ok(alpha)
}

fn quiescence(
    pos: &mut Position,
    mut alpha: i32,
    beta: i32,
    nodes: &mut u64,
    rep: &mut HashMap<u64, i32>,
    key_hist: &mut Vec<u64>,
    ply: usize,
    deadline: Option<Instant>,
    disable_nnue: bool,
    qdepth: i32,
    check_depth: i32,
) -> Result<i32, SearchTimeout> {
    *nodes += 1;
    raise_if_time_up(deadline, *nodes)?;

    if pos.halfmove >= 100 || rep.get(&pos.key).copied().unwrap_or(0) >= 3 {
        return Ok(value_draw(*nodes));
    }
    if ply > 0
        && alpha < 0
        && tun().upcoming_rep
        && upcoming_repetition(pos, key_hist, ply, rep)
    {
        let ds = value_draw(*nodes);
        if alpha < ds {
            alpha = ds;
            if alpha >= beta {
                return Ok(alpha);
            }
        }
    }

    let stand_pat = eval_current(pos, disable_nnue);
    if stand_pat >= beta {
        return Ok(beta);
    }
    if stand_pat > alpha {
        alpha = stand_pat;
    }
    if qdepth <= 0 {
        return Ok(alpha);
    }
    if deadline.is_some_and(|dl| dl.saturating_duration_since(Instant::now()).as_secs_f64() < 0.010)
    {
        return Ok(alpha);
    }

    let mut caps = pos.legal_captures();
    caps.sort_by(|&a, &b| see(pos, b).cmp(&see(pos, a)));

    for mv in caps {
        let s = see(pos, mv);
        if s < 0 && stand_pat + s + 50 < alpha {
            continue;
        }
        let u = pos.push(mv);
        *rep.entry(pos.key).or_insert(0) += 1;
        key_hist.push(pos.key);
        let score = match quiescence(
            pos,
            -beta,
            -alpha,
            nodes,
            rep,
            key_hist,
            ply + 1,
            deadline,
            disable_nnue,
            qdepth - 1,
            check_depth,
        ) {
            Ok(s) => -s,
            Err(e) => {
                key_hist.pop();
                let cnt = rep.get_mut(&pos.key).unwrap();
                *cnt -= 1;
                if *cnt <= 0 {
                    rep.remove(&pos.key);
                }
                pos.pop(u);
                return Err(e);
            }
        };
        key_hist.pop();
        let cnt = rep.get_mut(&pos.key).unwrap();
        *cnt -= 1;
        if *cnt <= 0 {
            rep.remove(&pos.key);
        }
        pos.pop(u);
        if score >= beta {
            return Ok(beta);
        }
        if score > alpha {
            alpha = score;
        }
    }

    if check_depth > 0 {
        let moves = pos.legal_moves();
        let mut checks = Vec::new();
        for mv in moves {
            if is_capture(pos, mv) {
                continue;
            }
            let mut p = pos.clone();
            let u = p.push(mv);
            if p.in_check(Some(p.side)) {
                checks.push(mv);
            }
            p.pop(u);
        }
        for mv in checks {
            let u = pos.push(mv);
            *rep.entry(pos.key).or_insert(0) += 1;
            key_hist.push(pos.key);
            let score = match quiescence(
                pos,
                -beta,
                -alpha,
                nodes,
                rep,
                key_hist,
                ply + 1,
                deadline,
                disable_nnue,
                qdepth - 1,
                check_depth - 1,
            ) {
                Ok(s) => -s,
                Err(e) => {
                    key_hist.pop();
                    let cnt = rep.get_mut(&pos.key).unwrap();
                    *cnt -= 1;
                    if *cnt <= 0 {
                        rep.remove(&pos.key);
                    }
                    pos.pop(u);
                    return Err(e);
                }
            };
            key_hist.pop();
            let cnt = rep.get_mut(&pos.key).unwrap();
            *cnt -= 1;
            if *cnt <= 0 {
                rep.remove(&pos.key);
            }
            pos.pop(u);
            if score >= beta {
                return Ok(beta);
            }
            if score > alpha {
                alpha = score;
            }
        }
    }
    Ok(alpha)
}

fn score_root_moves_for_substitute(
    pos: &mut Position,
    moves: &[Move],
    depth_full: i32,
    deadline: Option<Instant>,
    repetition_base: &HashMap<u64, i32>,
    key_history: &[u64],
    tt: &TranspositionTable,
    disable_nnue: bool,
) -> Result<Vec<(i32, Move)>, SearchTimeout> {
    if moves.is_empty() {
        return Ok(Vec::new());
    }
    if depth_full < 2 {
        return Ok(moves.iter().copied().map(|m| (0, m)).collect());
    }

    let mut nodes = 0u64;
    let mut killers = [[None, None]; MAX_PLY];
    let mut history = HashMap::new();
    let d_child = depth_full - 1;
    let mut ranked = Vec::with_capacity(moves.len());
    let mut rep0 = repetition_base.clone();
    if !rep0.contains_key(&pos.key) {
        rep0.insert(pos.key, 1);
    }
    let mut kh0 = key_history.to_vec();
    if kh0.is_empty() {
        kh0.push(pos.key);
    }

    for &mv in moves {
        raise_if_time_up(deadline, nodes)?;
        let u = pos.push(mv);
        *rep0.entry(pos.key).or_insert(0) += 1;
        let mut kh1 = kh0.clone();
        kh1.push(pos.key);
        let sc = alpha_beta(
            pos,
            d_child,
            -INF,
            INF,
            &mut nodes,
            tt,
            &mut killers,
            &mut history,
            &mut rep0,
            &mut kh1,
            1,
            deadline,
            true,
            disable_nnue,
            None,
        )
        .unwrap_or(-INF);
        let cnt = rep0.get_mut(&pos.key).unwrap();
        *cnt -= 1;
        if *cnt <= 0 {
            rep0.remove(&pos.key);
        }
        pos.pop(u);
        ranked.push((sc, mv));
    }

    ranked.sort_by(|a, b| b.0.cmp(&a.0));
    Ok(ranked)
}

fn filter_opening_quiet_king_walks(pos: &Position, moves: Vec<Move>) -> Vec<Move> {
    if pos.fullmove > 12 || pos.in_check(Some(pos.side)) {
        return moves;
    }
    let filtered: Vec<Move> = moves
        .iter()
        .copied()
        .filter(|mv| {
            if mv.is_castle {
                return true;
            }
            let piece = pos.board[mv.from_sq as usize];
            piece < 0 || piece % 6 != 5
        })
        .collect();
    if filtered.len() >= 4 {
        filtered
    } else {
        moves
    }
}

fn apply_root_overrides(
    pos: &Position,
    moves: &[Move],
    cur_best: Move,
    time_limit_s: Option<f64>,
) -> Move {
    if time_limit_s.is_none_or(|t| t > 0.25) {
        return cur_best;
    }
    let mut best_tb: Option<Move> = None;
    let mut best_tb_score = 0;
    for &mv in moves {
        let b = tb_simplify_bonus(pos, mv, time_limit_s);
        if b > best_tb_score {
            best_tb_score = b;
            best_tb = Some(mv);
        }
    }
    if best_tb.is_some_and(|_| best_tb_score >= 350_000) {
        return best_tb.unwrap();
    }
    let mut best_defl = 0;
    let mut best_defl_mv = None;
    for &mv in moves {
        let b = pawn_deflection_bonus(pos, mv, 4);
        if b > best_defl {
            best_defl = b;
            best_defl_mv = Some(mv);
        }
    }
    if best_defl >= 500_000 {
        if let Some(m) = best_defl_mv {
            return m;
        }
    }
    cur_best
}

pub trait Agent: Send {
    fn choose_move(
        &mut self,
        pos: &Position,
        time_limit_s: Option<f64>,
        depth_limit: Option<i32>,
        repetition_base: Option<&HashMap<u64, i32>>,
        key_history: Option<&[u64]>,
        search_time: Option<SearchTime>,
    ) -> Option<Move>;
    /// Background search while opponent thinks (fills TT; no move returned).
    fn ponder(
        &mut self,
        _pos: &Position,
        _cancel: Arc<AtomicBool>,
        _search_time: Option<SearchTime>,
    ) {
    }
    fn last_info_string(&self) -> Option<&str>;

    /// One search under a hard deadline; used by `choose_move_cancellable`, which sets the
    /// cancel flag for this thread. The default ignores the deadline's fine control and
    /// reports depth 0 and 0 nodes.
    fn choose_move_hard_limit(
        &mut self,
        pos: &Position,
        depth_limit: Option<i32>,
        hard_limit_ms: u64,
        _deadline: Instant,
        repetition_base: Option<&HashMap<u64, i32>>,
        key_history: Option<&[u64]>,
    ) -> SearchOutcome {
        match self.choose_move(
            pos,
            Some(hard_limit_ms as f64 / 1000.0),
            depth_limit,
            repetition_base,
            key_history,
            None,
        ) {
            Some(mv) => SearchOutcome::Move(mv, 0, 0),
            None => SearchOutcome::NoMove,
        }
    }
}

/// Result of `choose_move_cancellable` (`api.md` §1).
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum SearchOutcome {
    /// Move, last completed depth (0 for book, forced or random moves), nodes searched.
    Move(Move, i32, u64),
    /// The cancel flag was set; the move must not be played.
    Cancelled,
    /// The side to move has no legal move.
    NoMove,
    /// The skill needs NNUE and no network is loaded (bridge `err code=nnue_missing`).
    NnueMissing,
}

/// Searches `pos` to `depth_limit` (and the skill's cap) unless `hard_limit_ms` runs out,
/// then returns the best move of the last finished depth. Setting `cancel` stops the search
/// at the next node check (`Cancelled`). Never reads environment variables and never writes
/// to stdout. `repetition` counts the positions of the game so far; `key_history` is the
/// list of their keys, oldest first, ending with `pos.key` (both may be empty).
pub fn choose_move_cancellable(
    agent: &mut dyn Agent,
    pos: &Position,
    depth_limit: Option<i32>,
    hard_limit_ms: u64,
    repetition: &HashMap<u64, i32>,
    key_history: &[u64],
    cancel: Arc<AtomicBool>,
) -> SearchOutcome {
    let deadline = Instant::now() + Duration::from_millis(hard_limit_ms);
    if cancel.load(Ordering::Relaxed) {
        return SearchOutcome::Cancelled;
    }
    if pos.legal_moves().is_empty() {
        return SearchOutcome::NoMove;
    }
    let _scope = SearchScope::enter(Some(Arc::clone(&cancel)), Tunables::PHONE);
    let rep = (!repetition.is_empty()).then_some(repetition);
    let keys = (!key_history.is_empty()).then_some(key_history);
    let out = agent.choose_move_hard_limit(pos, depth_limit, hard_limit_ms, deadline, rep, keys);
    if cancel.load(Ordering::Relaxed) {
        SearchOutcome::Cancelled
    } else {
        out
    }
}

pub struct RandomAgent {
    last_info_string: Option<String>,
    /// Seeded generator for reproducible games; `None` uses the thread RNG.
    rng: Option<StdRng>,
}

impl RandomAgent {
    pub fn new() -> Self {
        Self {
            last_info_string: None,
            rng: None,
        }
    }

    /// Same seed, same positions → same moves.
    pub fn with_seed(seed: u64) -> Self {
        Self {
            last_info_string: None,
            rng: Some(StdRng::seed_from_u64(seed)),
        }
    }
}

impl Default for RandomAgent {
    fn default() -> Self {
        Self::new()
    }
}

impl Agent for RandomAgent {
    fn choose_move(
        &mut self,
        pos: &Position,
        _time_limit_s: Option<f64>,
        _depth_limit: Option<i32>,
        _repetition_base: Option<&HashMap<u64, i32>>,
        _key_history: Option<&[u64]>,
        _search_time: Option<SearchTime>,
    ) -> Option<Move> {
        self.last_info_string = None;
        let moves = pos.legal_moves();
        if moves.is_empty() {
            return None;
        }
        match self.rng.as_mut() {
            Some(rng) => moves.choose(rng).copied(),
            None => moves.choose(&mut rand::thread_rng()).copied(),
        }
    }

    fn last_info_string(&self) -> Option<&str> {
        self.last_info_string.as_deref()
    }
}

pub struct MinimaxAgent {
    /// 2..=10 for `new`; 0 for an agent built with `with_skill`.
    pub level: u8,
    skill: SkillConfig,
    base_depth: i32,
    tt: TranspositionTable,
    last_info_string: Option<String>,
    /// SF `bestPreviousAverageScore` — final score from the prior search.
    last_root_avg_score: Option<f64>,
    /// Last completed iterative-deepening depth of the last search (0: no search ran).
    last_depth: i32,
    /// Nodes visited by the last search.
    last_nodes: u64,
}

/// Depth limit of a hard-limit search when neither the caller nor the skill caps it.
const UNCAPPED_MAX_DEPTH: i32 = 32;

impl MinimaxAgent {
    pub fn new(level: u8) -> Self {
        let level = level.clamp(2, 10);
        Self::build(level, skill_for_level(level))
    }

    /// Agent with an explicit skill (the app's level table, `levels.rs`).
    pub fn with_skill(skill: SkillConfig) -> Self {
        Self::build(0, skill)
    }

    fn build(level: u8, skill: SkillConfig) -> Self {
        Self {
            level,
            skill,
            base_depth: 7,
            tt: TranspositionTable::default(),
            last_info_string: None,
            last_root_avg_score: None,
            last_depth: 0,
            last_nodes: 0,
        }
    }

    pub fn skill(&self) -> SkillConfig {
        self.skill
    }

    /// `hard_deadline`: the phone path (`choose_move_cancellable`). Iterative deepening runs
    /// to the depth cap unless the deadline is reached, then the best move of the last
    /// finished depth is returned. No soft time management, no minimum-depth floor.
    #[allow(clippy::too_many_arguments)]
    fn choose_move_inner(
        &mut self,
        pos: &Position,
        time_limit_s: Option<f64>,
        depth_limit: Option<i32>,
        repetition_base: Option<&HashMap<u64, i32>>,
        key_history: Option<&[u64]>,
        search_time: Option<SearchTime>,
        pondering: bool,
        hard_deadline: Option<Instant>,
    ) -> Option<Move> {
        self.last_info_string = None;
        self.last_depth = 0;
        self.last_nodes = 0;
        let hard = hard_deadline.is_some();
        let key_hist: Vec<u64> = key_history
            .map(|k| k.to_vec())
            .unwrap_or_else(|| vec![pos.key]);

        // The hard-limit path does not use the clock-based time manager: `timeman::search_deadline`
        // treats the budget as the whole remaining clock and keeps 2.5 s back, which is why a
        // `movetime 1000` search stopped after ~50 ms (engine-audit §7).
        let search_time = if hard { None } else { search_time };
        let st = search_time.or_else(|| {
            if hard {
                return None;
            }
            time_limit_s.map(|t| {
                let overhead = tun().move_overhead_ms.max(0) as u64;
                SearchTime::from_seconds(t, overhead)
            })
        });
        let time_limit_s = st.map(|s| s.maximum_s()).or(time_limit_s);
        let cfg = self.skill;
        let disable_nnue = cfg.disable_nnue;

        if !pondering {
            if !cfg.no_opening_book {
                if let Some(m) = pick_book_move(pos, OPENING_BOOK_MAX_FULLMOVE) {
                    return return_with_uci_info(pos, m, disable_nnue, pondering);
                }
            }

            if !cfg.no_exp_book {
                if let Some(uci) = experience_book::lookup_uci(pos) {
                    if let Some(m) = pos.find_move_uci(&uci) {
                        return return_with_uci_info(pos, m, disable_nnue, pondering);
                    }
                }
            }

            if let Some(eg) = mate_mode::endgame_tb_mate_mode_bestmove(pos, &tun().mate) {
                let msg = format!("endgame_tb {}", eg.uci());
                self.last_info_string = Some(msg);
                return return_with_uci_info(pos, eg, disable_nnue, pondering);
            }
        }

        let fen = pos.to_fen();
        let mut syzygy_candidates: Option<std::collections::HashSet<String>> = None;

        if !pondering && !cfg.no_syzygy {
            if let Some(cands) = syzygy_345::probe_bestmoves(&fen) {
                if cands.len() == 1 {
                    let bm_uci = &cands[0];
                    if let Some(m) = pos.find_move_uci(bm_uci) {
                        self.last_info_string = Some(format!("syzygy hit best={bm_uci}"));
                        return return_with_uci_info(pos, m, disable_nnue, pondering);
                    }
                } else if !cands.is_empty() {
                    syzygy_candidates = Some(cands.into_iter().collect());
                    self.last_info_string = Some(format!(
                        "syzygy tie n={}",
                        syzygy_candidates.as_ref().unwrap().len()
                    ));
                }
            }
        }

        let mut moves = pos.legal_moves();
        if moves.is_empty() {
            return None;
        }
        moves = filter_opening_quiet_king_walks(pos, moves);
        if !pondering {
            if let Some(rep_base) = repetition_base {
                let kh: Vec<u64> = key_history
                    .map(|k| k.to_vec())
                    .unwrap_or_else(|| vec![pos.key]);
                let n_before = moves.len();
                moves = filter_repetition_draw_moves(pos, moves, rep_base, &kh, disable_nnue);
                if moves.len() < n_before {
                    let msg = format!("avoid_rep kept={}", moves.len());
                    self.last_info_string = Some(match self.last_info_string.take() {
                        Some(s) => format!("{s} {msg}"),
                        None => msg,
                    });
                }
            }
        }
        if moves.len() == 1 {
            return if pondering {
                None
            } else {
                return_with_uci_info(pos, moves[0], disable_nnue, false)
            };
        }

        if !pondering {
            if let Some(mv) = immediate_mate_move(pos) {
                self.last_info_string = Some(format!("mate_in_1 {}", mv.uci()));
                return return_with_uci_info(pos, mv, disable_nnue, false);
            }
        }

        if let Some(ref cands) = syzygy_candidates {
            let filtered: Vec<Move> = moves
                .iter()
                .copied()
                .filter(|m| cands.contains(&m.uci()))
                .collect();
            if !filtered.is_empty() {
                moves = filtered;
            } else if !pondering {
                // UCI mismatch or search drift — fall back to TB best move.
                if let Some(bm) = syzygy_345::probe_bestmove(&fen) {
                    if let Some(mv) = pos.find_move_uci(&bm) {
                        self.last_info_string = Some(format!(
                            "syzygy filter_miss fallback={bm}"
                        ));
                        return return_with_uci_info(pos, mv, disable_nnue, false);
                    }
                }
            }
        }

        // Simple conversion rule: if we're ahead and can immediately trade queens
        if !pondering && material_balance_cp(pos) >= 200 && king_comfort_safe(pos) {
            for &mv in &moves {
                if queen_trade_bonus(pos, mv) > 0 {
                    return return_with_uci_info(pos, mv, disable_nnue, false);
                }
            }
        }

        if !pondering && time_limit_s.is_some_and(|t| t <= 0.20) {
            let mut best_tb = None;
            let mut best_tb_score = -INF;
            let mut p = pos.clone();
            for &mv in &moves {
                let b = tb_simplify_bonus(pos, mv, time_limit_s);
                if b <= 0 {
                    continue;
                }
                let u = p.push(mv);
                let tbm = if !cfg.no_syzygy {
                    syzygy_345::probe_bestmove(&p.to_fen())
                } else {
                    None
                };
                let s = b + if tbm.is_some() { 300_000 } else { 0 };
                p.pop(u);
                if s > best_tb_score {
                    best_tb_score = s;
                    best_tb = Some(mv);
                }
            }
            if best_tb.is_some() {
                return best_tb;
            }
        }

        if !pondering {
            if let Some(mm) = mate_mode::mate_mode_bestmove(pos, time_limit_s, repetition_base, &tun().mate) {
                let msg = format!("mate_mode {}", mm.uci());
                self.last_info_string = Some(match self.last_info_string.take() {
                    Some(s) => format!("{s} {msg}"),
                    None => msg,
                });
                return Some(mm);
            }
        }

        let deadline = if pondering {
            None
        } else if hard_deadline.is_some() {
            hard_deadline
        } else if let Some(st) = st {
            timeman::search_deadline(&st)
        } else if time_limit_s.is_some_and(|t| t > 0.0) {
            let overhead_ms = tun().move_overhead_ms;
            let overhead_s = (overhead_ms as f64 / 1000.0).clamp(0.0, 1.0);
            let budget_s = ((time_limit_s.unwrap() - overhead_s).max(0.0)) * 0.92;
            Some(Instant::now() + std::time::Duration::from_secs_f64(budget_s))
        } else {
            None
        };

        let mut nodes = 0u64;
        let mut killers = [[None, None]; MAX_PLY];
        let mut history = HashMap::new();

        let mut best = moves[0];
        let mut best_static = -INF;
        let mut root_hist = HashMap::new();
        let mut p = pos.clone();
        for &mv in &moves {
            if past_deadline(deadline) || search_cancelled() {
                break;
            }
            let defl = pawn_deflection_bonus(pos, mv, 4);
            let tb_simpl = tb_simplify_bonus(pos, mv, time_limit_s);
            let qtrade = queen_trade_bonus(pos, mv);
            let u = p.push(mv);
            let mut sc = -eval_current(&p, disable_nnue);
            sc += defl / 3000;
            sc += tb_simpl / 6000;
            sc += qtrade / 6000;
            sc += static_root_promo_bias(mv);
            p.pop(u);
            root_hist.insert(mv_key(mv), sc);
            if sc > best_static {
                best_static = sc;
                best = mv;
            }
        }
        let mut root_static_scores: Vec<i32> = root_hist.values().copied().collect();
        root_static_scores.sort_by(|a, b| b.cmp(a));
        let static_root_gap_cp = if root_static_scores.len() >= 2 {
            root_static_scores[0] - root_static_scores[1]
        } else {
            0
        };
        history.extend(root_hist);

        let min_d = if hard { 1 } else { cfg.min_search_depth.max(1) };

        let mut last_score = 0;
        let mut prev_best_uci: Option<String> = None;
        let mut iter_values = [0i32; 4];
        let mut iter_idx = 0usize;
        let best_previous_avg = self.last_root_avg_score.unwrap_or(0.0);
        let mut last_best_move_depth = 0i32;
        let mut best_move_changes = 0u32;
        let mut previous_time_reduction = 1.0f64;
        let t_start = Instant::now();

        let mut max_depth = if hard {
            UNCAPPED_MAX_DEPTH
        } else {
            self.base_depth + if deadline.is_some() { 12 } else { 0 }
        };
        if let Some(st) = st {
            let budget_s = st.maximum_ms / 1000.0;
            if budget_s < 2.5 {
                max_depth = max_depth.min(self.base_depth + 1);
            } else if budget_s < 5.0 {
                max_depth = max_depth.min(self.base_depth + 4);
            } else if budget_s < 10.0 {
                max_depth = max_depth.min(self.base_depth + 7);
            }
        }
        if let Some(d) = depth_limit {
            max_depth = d.max(1);
        }
        if let Some(cap) = cfg.quick_depth_cap {
            max_depth = max_depth.min(cap.max(1));
        }
        if cfg.shallow_one_prob > 0.0 && rand::thread_rng().gen::<f64>() < cfg.shallow_one_prob {
            max_depth = max_depth.min(1);
        }
        if !hard && cfg.min_search_depth > 1 {
            max_depth = max_depth.max(min_d);
        }

        let low_time = time_limit_s.is_some_and(|t| t <= 0.35);
        let mut last_finished_depth = 0;
        let rep_base: HashMap<u64, i32> = repetition_base
            .cloned()
            .unwrap_or_else(|| {
                let mut m = HashMap::new();
                m.insert(pos.key, 1);
                m
            });

        'depth: for d in 1..=max_depth {
            if d > min_d && (search_cancelled() || past_deadline(deadline)) {
                break;
            }
            let dl = search_deadline_for_depth(d, min_d, deadline);
            let nodes_at_depth = nodes;
            let score = if low_time {
                let alpha = -INF;
                let beta = INF;
                match search_at_depth(
                    pos,
                    d,
                    alpha,
                    beta,
                    &mut nodes,
                    &self.tt,
                    &mut killers,
                    &mut history,
                    &rep_base,
                    &key_hist,
                    dl,
                    disable_nnue,
                    time_limit_s,
                ) {
                    Ok(s) => s,
                    Err(SearchTimeout) => {
                        if pondering {
                            break 'depth;
                        }
                        if last_finished_depth >= min_d {
                            self.last_nodes = nodes;
                            return Some(apply_root_overrides(pos, &moves, best, time_limit_s));
                        }
                        break 'depth;
                    }
                }
            } else {
                let mut alpha = last_score - 50;
                let mut beta = last_score + 50;
                let mut depth_score = last_score;
                loop {
                    if d > min_d && (search_cancelled() || past_deadline(deadline)) {
                        if pondering {
                            break 'depth;
                        }
                        if last_finished_depth >= min_d {
                            self.last_nodes = nodes;
                            return Some(apply_root_overrides(pos, &moves, best, time_limit_s));
                        }
                        break 'depth;
                    }
                    match search_at_depth(
                        pos,
                        d,
                        alpha,
                        beta,
                        &mut nodes,
                        &self.tt,
                        &mut killers,
                        &mut history,
                        &rep_base,
                        &key_hist,
                        dl,
                        disable_nnue,
                        time_limit_s,
                    ) {
                        Ok(s) if s <= alpha => {
                            alpha -= 200;
                        }
                        Ok(s) if s >= beta => {
                            beta += 200;
                        }
                        Ok(s) => {
                            depth_score = s;
                            break;
                        }
                        Err(SearchTimeout) => {
                            if pondering {
                                break 'depth;
                            }
                            if last_finished_depth >= min_d {
                                self.last_nodes = nodes;
                                return Some(apply_root_overrides(pos, &moves, best, time_limit_s));
                            }
                            break 'depth;
                        }
                    }
                }
                depth_score
            };

            let (_, _, tt_best) = self.tt.probe(pos.key, 0, -INF, INF);
            if let Some(ttm) = tt_best {
                let tuci = ttm.uci();
                if moves.iter().any(|m| m.uci() == tuci) {
                    if let Some(m) = moves.iter().find(|m| m.uci() == tuci) {
                        best = *m;
                    }
                }
            }

            if search_info_enabled() {
                let elapsed = t_start.elapsed().as_secs_f64();
                let nps = (nodes as f64 / elapsed.max(1e-9)) as u64;
                emit_v4_info_line(&format!(
                    "[v4-info] depth={d} score={score} best={} nodes={nodes} nps={nps} elapsed={:.2}s",
                    best.uci(),
                    elapsed
                ));
            }

            if !pondering {
                let elapsed = t_start.elapsed().as_secs_f64();
                let pv = extract_pv_from_tt(pos, &self.tt, 16);
                emit_uci_info(d, score, nodes, elapsed, &pv);
            }

            last_finished_depth = d;
            last_score = score;
            self.last_depth = d;
            self.last_nodes = nodes;

            if prev_best_uci.as_deref() != Some(best.uci().as_str()) {
                if prev_best_uci.is_some() {
                    best_move_changes += 1;
                }
                last_best_move_depth = d;
            }
            prev_best_uci = Some(best.uci());

            if let (Some(st), Some(_dl)) = (st, deadline) {
                let elapsed_ms = t_start.elapsed().as_secs_f64() * 1000.0;
                let nodes_this_depth = nodes.saturating_sub(nodes_at_depth);
                let (stop, tr) = timeman::should_stop_iteration(
                    elapsed_ms,
                    st,
                    d,
                    score,
                    iter_values[iter_idx],
                    best_previous_avg,
                    last_best_move_depth,
                    best_move_changes,
                    previous_time_reduction,
                    moves.len(),
                    nodes_this_depth,
                    nodes,
                    static_root_gap_cp,
                );
                iter_values[iter_idx] = score;
                iter_idx = (iter_idx + 1) & 3;
                previous_time_reduction = tr;
                if stop && d >= min_d {
                    break;
                }
            }
        }

        if pondering {
            self.last_root_avg_score = Some(last_score as f64);
            return None;
        }

        let mut pick = best;
        let want_sub = cfg.always_second_best
            || (cfg.second_best_prob > 0.0
                && rand::thread_rng().gen::<f64>() < cfg.second_best_prob);
        self.last_nodes = nodes;
        if want_sub && moves.len() >= 2 && last_finished_depth > 0 {
            // Hard-limit path: rank at the depth the level reached, so a depth-1 level does
            // not spend a depth-4 search on every root move.
            let rank_d = if hard {
                last_finished_depth.max(2)
            } else {
                (4.max(last_finished_depth)).min(7)
            };
            if deadline.is_none_or(|dl| dl.saturating_duration_since(Instant::now()).as_secs_f64() > 0.06)
            {
                let mut p = pos.clone();
                if let Ok(ranked) = score_root_moves_for_substitute(
                    &mut p,
                    &moves,
                    rank_d,
                    deadline,
                    &rep_base,
                    &key_hist,
                    &self.tt,
                    disable_nnue,
                ) {
                    if ranked.len() >= 2 {
                        pick = ranked[1].1;
                    }
                }
            }
        }

        self.last_root_avg_score = Some(last_score as f64);

        Some(apply_root_overrides(pos, &moves, pick, time_limit_s))
    }
}

fn search_at_depth(
    pos: &Position,
    depth: i32,
    alpha: i32,
    beta: i32,
    nodes: &mut u64,
    tt: &TranspositionTable,
    killers: &mut [[Option<MvKey>; 2]; MAX_PLY],
    history: &mut HashMap<MvKey, i32>,
    rep_base: &HashMap<u64, i32>,
    key_hist_base: &[u64],
    deadline: Option<Instant>,
    disable_nnue: bool,
    time_limit_s: Option<f64>,
) -> Result<i32, SearchTimeout> {
    let mut p = pos.clone();
    let mut rep = rep_base.clone();
    let mut key_hist = key_hist_base.to_vec();
    if key_hist.is_empty() {
        key_hist.push(pos.key);
    }
    alpha_beta(
        &mut p,
        depth,
        alpha,
        beta,
        nodes,
        tt,
        killers,
        history,
        &mut rep,
        &mut key_hist,
        0,
        deadline,
        true,
        disable_nnue,
        time_limit_s,
    )
}

impl Agent for MinimaxAgent {
    fn choose_move(
        &mut self,
        pos: &Position,
        time_limit_s: Option<f64>,
        depth_limit: Option<i32>,
        repetition_base: Option<&HashMap<u64, i32>>,
        key_history: Option<&[u64]>,
        search_time: Option<SearchTime>,
    ) -> Option<Move> {
        let _scope = SearchScope::enter(None, Tunables::from_env());
        self.choose_move_inner(
            pos,
            time_limit_s,
            depth_limit,
            repetition_base,
            key_history,
            search_time,
            false,
            None,
        )
    }

    fn ponder(
        &mut self,
        pos: &Position,
        cancel: Arc<AtomicBool>,
        search_time: Option<SearchTime>,
    ) {
        let _scope = SearchScope::enter(Some(cancel), Tunables::from_env());
        let _ = self.choose_move_inner(pos, None, None, None, None, search_time, true, None);
    }

    fn choose_move_hard_limit(
        &mut self,
        pos: &Position,
        depth_limit: Option<i32>,
        hard_limit_ms: u64,
        deadline: Instant,
        repetition_base: Option<&HashMap<u64, i32>>,
        key_history: Option<&[u64]>,
    ) -> SearchOutcome {
        // Levels that need NNUE never fall back silently to the classical evaluation.
        if !self.skill.disable_nnue && !sf_nnue_bridge::nnue_available() {
            return SearchOutcome::NnueMissing;
        }
        match self.choose_move_inner(
            pos,
            Some(hard_limit_ms as f64 / 1000.0),
            depth_limit,
            repetition_base,
            key_history,
            None,
            false,
            Some(deadline),
        ) {
            Some(mv) => SearchOutcome::Move(mv, self.last_depth, self.last_nodes),
            None => SearchOutcome::NoMove,
        }
    }

    fn last_info_string(&self) -> Option<&str> {
        self.last_info_string.as_deref()
    }
}

pub fn get_agent(level: u8) -> Box<dyn Agent> {
    let lv = level.clamp(1, 10);
    let lv = if level_policy::is_level_allowed(lv, None) {
        lv
    } else {
        level_policy::clamp_level(lv, None)
    };
    if lv <= 1 {
        Box::new(RandomAgent::new())
    } else {
        Box::new(MinimaxAgent::new(lv))
    }
}

#[cfg(test)]
mod search_tests {
    use super::*;
    use crate::engine::position::Position;

    #[test]
    fn root_move_scores_scotch() {
        std::env::set_var("SF_NNUE", "0");
        let fen = "rnbqkbnr/pppp1ppp/8/4p3/2N1P3/5N2/PPPP1PPP/R1BQKB1R b KQkq - 5 6";
        let pos = Position::from_fen(fen).unwrap();
        let moves = pos.legal_moves();
        let mut scored = Vec::new();
        for mv in moves {
            let mut p = pos.clone();
            let u = p.push(mv);
            let mut nodes = 0u64;
            let mut killers = [[None, None]; MAX_PLY];
            let mut history = HashMap::new();
            let mut rep = HashMap::new();
            rep.insert(p.key, 1);
            let mut key_hist = vec![pos.key, p.key];
            let tt = TranspositionTable::default();
            let s = alpha_beta(
                &mut p,
                2,
                -INF,
                INF,
                &mut nodes,
                &tt,
                &mut killers,
                &mut history,
                &mut rep,
                &mut key_hist,
                1,
                None,
                true,
                true,
                None,
            )
            .unwrap();
            scored.push((mv.uci(), -s));
            p.pop(u);
        }
        scored.sort_by_key(|(_, s)| -s);
        eprintln!("depth-3 root scores (child depth 2): {:?}", &scored[..12.min(scored.len())]);
        eprintln!("best: {}", scored[0].0);
    }

    #[test]
    fn debug_after_ke7() {
        use crate::engine::evaluation::evaluate;
        std::env::set_var("SF_NNUE", "0");
        std::env::set_var("V4_UPCOMING_REP_EN", "0");
        let _scope = SearchScope::enter(None, Tunables::from_env());
        let fen = "rnbqkbnr/pppp1ppp/8/4p3/2N1P3/5N2/PPPP1PPP/R1BQKB1R b KQkq - 5 6";
        let pos = Position::from_fen(fen).unwrap();
        let mv = pos.find_move_uci("e8e7").unwrap();
        let mut p = pos.clone();
        let u = p.push(mv);
        eprintln!("after e8e7 fen: {}", p.to_fen());
        eprintln!("legal moves: {}", p.legal_moves().len());
        eprintln!("in_check white: {}", p.in_check(Some(p.side)));
        eprintln!("eval white: {}", evaluate(&p));
        let mut nodes = 0u64;
        let mut killers = [[None, None]; MAX_PLY];
        let mut history = HashMap::new();
        let mut rep = HashMap::new();
        rep.insert(p.key, 1);
        let key_hist = vec![pos.key, p.key];
        let tt = TranspositionTable::default();
        for d in 1..=4 {
            let s = alpha_beta(
                &mut p.clone(),
                d,
                -INF,
                INF,
                &mut nodes,
                &tt,
                &mut killers,
                &mut history,
                &mut rep.clone(),
                &mut key_hist.clone(),
                0,
                None,
                true,
                true,
                None,
            )
            .unwrap();
            eprintln!("after e8e7 search depth={d} score={s}");
        }
        p.pop(u);
    }

    #[test]
    fn full_root_search_scotch() {
        std::env::set_var("SF_NNUE", "0");
        let fen = "rnbqkbnr/pppp1ppp/8/4p3/2N1P3/5N2/PPPP1PPP/R1BQKB1R b KQkq - 5 6";
        let pos = Position::from_fen(fen).unwrap();
        for depth in 1..=5 {
            std::env::set_var("V4_UPCOMING_REP_EN", "0");
            let _scope = SearchScope::enter(None, Tunables::from_env());
            let tt = TranspositionTable::default();
            let mut nodes = 0u64;
            let mut killers = [[None, None]; MAX_PLY];
            let mut history = HashMap::new();
            let mut rep = HashMap::new();
            rep.insert(pos.key, 1);
            let key_hist = vec![pos.key];
            let s = search_at_depth(
                &pos,
                depth,
                -INF,
                INF,
                &mut nodes,
                &tt,
                &mut killers,
                &mut history,
                &rep,
                &key_hist,
                None,
                true,
                None,
            )
            .unwrap();
            let (_, _, tt_best) = tt.probe(pos.key, 0, -INF, INF);
            eprintln!(
                "depth={depth} score={s} tt_best={:?}",
                tt_best.map(|m| m.uci())
            );
            assert_ne!(tt_best.map(|m| m.uci()), Some("e8e7".to_string()));
        }
    }

    #[test]
    fn legal_moves_reject_king_into_check() {
        std::env::set_var("SF_NNUE", "0");
        // g2: only Ng3 blocks Qh4+; e1f2 walks into check.
        let fen = "rn2kb1r/ppp2ppp/8/3pP3/4n2q/5P2/PPPPN2P/R1BQKB1R w KQkq - 1 8";
        let pos = Position::from_fen(fen).unwrap();
        let legal: Vec<String> = pos.legal_moves().into_iter().map(|m| m.uci()).collect();
        assert_eq!(legal, vec!["e2g3"]);
        assert!(pos.find_move_uci("e1f2").is_none());

        // g1: black king cannot step to e6 with white bishop on c7.
        let fen2 = "r4b1r/ppBkpppp/2n2n2/5P2/2p5/2N4P/PP2PQB1/R3K1NR b KQ - 0 14";
        let pos2 = Position::from_fen(fen2).unwrap();
        assert!(pos2.find_move_uci("d7e6").is_none());

        let mut agent = MinimaxAgent::new(10);
        let mv = agent
            .choose_move(&pos, Some(0.5), None, None, None, None)
            .expect("move");
        assert_eq!(mv.uci(), "e2g3");
    }

    #[test]
    fn null_move_search_does_not_panic() {
        std::env::set_var("SF_NNUE", "0");
        std::env::set_var("V4_PVS", "0");
        std::env::set_var("V4_NULL_MOVE", "1");
        std::env::set_var("V4_RAZORING", "0");
        std::env::set_var("V4_FUTILITY", "0");
        std::env::set_var("V4_IID", "0");
        let _scope = SearchScope::enter(None, Tunables::from_env());
        let fen = "rn1qkb1r/ppp2ppp/3ppnb1/8/2PP1PP1/2N4P/PP2P3/R1BQKBNR w KQkq - 0 7";
        let mut pos = Position::from_fen(fen).unwrap();
        let key0 = pos.key;
        let mut nodes = 0u64;
        let mut killers = [[None, None]; MAX_PLY];
        let mut history = HashMap::new();
        let mut rep = HashMap::new();
        rep.insert(key0, 1);
        let mut key_hist = vec![key0];
        let tt = TranspositionTable::default();
        let s = alpha_beta(
            &mut pos,
            6,
            -INF,
            INF,
            &mut nodes,
            &tt,
            &mut killers,
            &mut history,
            &mut rep,
            &mut key_hist,
            0,
            None,
            true,
            true,
            None,
        );
        assert!(s.is_ok(), "search failed: {:?}", s);
        assert_eq!(pos.key, key0);
    }
}
