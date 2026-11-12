//! `test-strategy.md` §2.9: NNUE, host build (T26). Run with `cargo test --features nnue`.
//! Load, evaluation sanity, agreement with the classical evaluation, level gating once loaded,
//! and 200 repeated level-7 searches. Missing and damaged files are in `nnue_load_errors.rs`
//! (a separate process: the loaded network is global).

#![cfg(feature = "nnue")]

mod nnue_common;

use std::collections::HashMap;
use std::sync::atomic::AtomicBool;
use std::sync::{Arc, Mutex, OnceLock};

use nnue_common::{big_path, rss_kb, Lcg};
use oneboard_engine::{best_move_str, init_nnue_str, version_str};
use oppochess::engine::agents_v4::{choose_move_cancellable, SearchOutcome};
use oppochess::engine::evaluation::evaluate;
use oppochess::engine::levels::level_spec;
use oppochess::engine::sf_nnue_bridge::eval_white_cp_fen;
use oppochess::rules::parse_fen_strict;
use oppochess::{MinimaxAgent, Position};

const START: &str = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";

/// `best_move_str` allows one search per process.
static SEARCH_LOCK: Mutex<()> = Mutex::new(());

fn loaded() {
    static ONCE: OnceLock<()> = OnceLock::new();
    ONCE.get_or_init(|| {
        let resp = init_nnue_str(&big_path());
        assert_eq!(resp, "ok", "init_nnue_str: {resp}");
    });
}

fn nnue_white(fen: &str) -> i32 {
    let pos = parse_fen_strict(fen).unwrap();
    eval_white_cp_fen(pos.key, fen, false).expect("NNUE evaluation")
}

/// Colour-flipped FEN (ranks reversed, case swapped, side to move swapped). Castling and en
/// passant are cleared: the test positions have neither.
fn mirror(fen: &str) -> String {
    let f: Vec<&str> = fen.split(' ').collect();
    let board: Vec<String> = f[0]
        .split('/')
        .rev()
        .map(|r| {
            r.chars()
                .map(|c| if c.is_ascii_uppercase() { c.to_ascii_lowercase() } else { c.to_ascii_uppercase() })
                .collect()
        })
        .collect();
    let stm = if f[1] == "w" { "b" } else { "w" };
    format!("{} {stm} - - {} {}", board.join("/"), f[4], f[5])
}

/// A position after `plies` random legal moves from the start, or None if the game ended first.
fn random_position(rng: &mut Lcg, plies: usize) -> Option<Position> {
    let mut pos = parse_fen_strict(START).unwrap();
    for _ in 0..plies {
        let moves = pos.legal_moves();
        if moves.is_empty() {
            return None;
        }
        pos.push(moves[rng.below(moves.len())]);
    }
    if pos.legal_moves().is_empty() {
        None
    } else {
        Some(pos)
    }
}

#[test]
fn load_succeeds_and_version_reports_it() {
    loaded();
    assert_eq!(init_nnue_str(&big_path()), "ok", "a second load is a no-op");
    assert_eq!(
        version_str(),
        format!("engine={} nnue_built=1 nnue_loaded=1", env!("CARGO_PKG_VERSION"))
    );
}

#[test]
fn evaluation_sanity() {
    loaded();
    let start = nnue_white(START);
    assert!(start.abs() <= 60, "start position: {start} cp");

    // White a queen up, and its mirror (Black a queen up).
    let queen_up = "rnb1kbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w - - 0 1";
    let cp = nnue_white(queen_up);
    assert!(cp > 500, "white a queen up: {cp} cp");
    let mirrored = nnue_white(&mirror(queen_up));
    assert!(mirrored < -500, "black a queen up: {mirrored} cp");

    // A quiet middlegame and its mirror have opposite signs.
    let fen = "r2q1rk1/ppp2ppp/2n1bn2/3p4/3P4/2NBPN2/PP3PPP/R2Q1RK1 w - - 4 9";
    let (a, b) = (nnue_white(fen), nnue_white(&mirror(fen)));
    assert!(a.signum() == -b.signum() || (a.abs() <= 30 && b.abs() <= 30), "{a} vs mirrored {b}");
}

#[test]
fn agreement_with_classical_on_50_positions() {
    loaded();
    let mut rng = Lcg(26);
    let mut checked = 0;
    let mut positions = 0;
    while positions < 50 {
        let plies = 10 + rng.below(50);
        let Some(pos) = random_position(&mut rng, plies) else { continue };
        if pos.in_check(None) {
            continue; // Stockfish's evaluation is not defined in check (the shim falls back)
        }
        positions += 1;
        let fen = pos.to_fen();
        let nnue = nnue_white(&fen);
        let classical = evaluate(&pos);
        if nnue.abs() > 300 && classical.abs() > 300 {
            checked += 1;
            assert_eq!(nnue.signum(), classical.signum(), "{fen}: nnue {nnue}, classical {classical}");
        }
    }
    assert!(checked > 0, "no position had both evaluations above 300 cp");
}

#[test]
fn level_gating_once_loaded() {
    loaded();
    let _l = SEARCH_LOCK.lock().unwrap_or_else(|e| e.into_inner());
    for level in [6, 7] {
        let resp = best_move_str(START, "e2e4", level, 100 + level as i64);
        assert!(resp.starts_with("ok\nmove="), "level {level}: {resp}");
    }
}

#[test]
fn repeat_200_level7_searches_at_depth_3() {
    loaded();
    let _l = SEARCH_LOCK.lock().unwrap_or_else(|e| e.into_inner());
    let spec = level_spec(7).unwrap();
    let skill = spec.skill().unwrap();
    let mut rng = Lcg(7);
    let mut run = |n: usize| {
        let mut done = 0;
        while done < n {
            let plies = 4 + rng.below(40);
            let Some(pos) = random_position(&mut rng, plies) else { continue };
            let mut agent = MinimaxAgent::with_skill(skill);
            let rep = HashMap::from([(pos.key, 1)]);
            let out = choose_move_cancellable(
                &mut agent,
                &pos,
                Some(3),
                spec.hard_limit_ms,
                &rep,
                &[pos.key],
                Arc::new(AtomicBool::new(false)),
            );
            assert!(matches!(out, SearchOutcome::Move(..)), "{}: {out:?}", pos.to_fen());
            done += 1;
        }
    };
    run(20); // warm-up: evaluation cache and allocator settle
    let before = rss_kb();
    run(200);
    let after = rss_kb();
    assert!(
        after <= before + before / 10,
        "memory grew from {before} kB to {after} kB (> 10 %)"
    );
}
