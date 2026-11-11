//! `test-strategy.md` §2.8: search control (T04).
//!
//! Levels 7 and 8 need a loaded NNUE network. These tests never load one, so they check that
//! the real level-7/8 spec returns `NnueMissing`, and run the same depth cap and hard limit
//! with the classical evaluation ("stand-in") for everything else. The NNUE versions of
//! these checks belong to T26.

use std::collections::HashMap;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;
use std::time::{Duration, Instant};

use oppochess::engine::agents_v4::{
    choose_move_cancellable, Agent, MinimaxAgent, SearchOutcome, SkillConfig,
};
use oppochess::engine::levels::{level_spec, LevelSpec, LEVELS};
use oppochess::engine::sf_nnue_bridge;
use oppochess::rules::{parse_fen_strict, status, GameStatus};
use oppochess::{Position, START_FEN};

const FENS: [&str; 14] = [
    START_FEN,
    "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1",
    "8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1",
    "r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1",
    "rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8",
    "r4rk1/1pp1qppp/p1np1n2/2b1p1B1/2B1P1b1/P1NP1N2/1PP1QPPP/R4RK1 w - - 0 10",
    "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1",
    "8/8/4k3/8/3K4/8/4P3/8 w - - 0 50",
    "8/5k2/8/8/8/8/3QK3/8 w - - 0 60",
    "8/P7/8/8/8/2k5/8/4K3 w - - 0 50",
    "4k3/8/8/8/8/8/4r3/4K3 w - - 0 40",
    "r1bq1rk1/pp2bppp/2n1pn2/3p4/2PP4/2N1PN2/PP1B1PPP/R2QKB1R w KQ - 0 9",
    "2r3k1/5ppp/p3p3/1p6/3P4/P3P3/1P3PPP/2R3K1 w - - 0 30",
    "r1b2rk1/pp1nqppp/2p1pn2/3p4/2PP4/2NBPN2/PPQ2PPP/R3K2R b KQ - 3 9",
];

/// Ten mate-in-one positions, not reachable from the opening book (fullmove > 5).
const MATE_IN_ONE: [&str; 10] = [
    "6k1/5ppp/8/8/8/8/5PPP/R5K1 w - - 0 20",
    "r1bqkbnr/pppp1ppp/2n5/4p3/2B1P3/5Q2/PPPP1PPP/RNB1K1NR w KQkq - 2 10",
    "r5k1/5ppp/8/8/8/8/5PPP/6K1 b - - 0 20",
    "7k/8/6K1/8/8/8/8/1Q6 w - - 0 40",
    "6rk/6pp/8/6N1/8/8/8/6K1 w - - 0 30",
    "k7/7R/8/8/8/8/8/K5R1 w - - 0 30",
    "1q6/8/8/8/8/6k1/8/7K b - - 0 40",
    "3r2k1/5ppp/8/8/8/8/5PPP/6K1 b - - 0 25",
    "6k1/5p1p/6pQ/8/8/2B5/8/6K1 w - - 0 30",
    "1k6/ppp5/8/8/8/8/8/K3R3 w - - 0 30",
];

const MIDDLEGAME: &str = "r4rk1/1pp1qppp/p1np1n2/2b1p1B1/2B1P1b1/P1NP1N2/1PP1QPPP/R4RK1 w - - 0 10";
const KIWIPETE: &str = "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1";

fn pos(fen: &str) -> Position {
    parse_fen_strict(fen).unwrap_or_else(|e| panic!("{fen}: {e:?}"))
}

/// 14 fixed positions plus 16 reached by seeded random play from the start: 30 in all.
fn thirty_positions() -> Vec<Position> {
    let mut out: Vec<Position> = FENS.iter().map(|f| pos(f)).collect();
    let random = level_spec(1).unwrap();
    let mut seed = 0u64;
    while out.len() < 30 {
        let mut agent = random.new_agent(Some(seed));
        let mut p = pos(START_FEN);
        for _ in 0..(8 + 3 * seed) {
            match search(random, agent.as_mut(), &p) {
                SearchOutcome::Move(mv, _, _) => {
                    p.push(mv);
                }
                _ => break,
            }
        }
        if !p.legal_moves().is_empty() {
            out.push(p);
        }
        seed += 1;
    }
    out
}

fn no_cancel() -> Arc<AtomicBool> {
    Arc::new(AtomicBool::new(false))
}

fn search(spec: &LevelSpec, agent: &mut dyn Agent, p: &Position) -> SearchOutcome {
    spec.search(agent, p, &HashMap::new(), &[], no_cancel())
}

/// Agent for a level; for 7–8 without a network, the classical stand-in with the same cap.
fn playable_agent(spec: &LevelSpec) -> Box<dyn Agent> {
    if spec.needs_nnue && !sf_nnue_bridge::nnue_available() {
        let skill = SkillConfig {
            disable_nnue: true,
            ..spec.skill().unwrap()
        };
        Box::new(MinimaxAgent::with_skill(skill))
    } else {
        spec.new_agent(Some(1))
    }
}

fn is_legal(p: &Position, mv_uci: &str) -> bool {
    p.legal_moves().iter().any(|m| m.uci() == mv_uci)
}

fn gives_mate(p: &Position, mv_uci: &str) -> bool {
    let mut q = p.clone();
    let mv = q.find_move_uci(mv_uci).unwrap();
    q.push(mv);
    status(&q, &[]) == GameStatus::Checkmate
}

fn legal_reply_at(level: u8) {
    // AC-06, AC-36
    let spec = level_spec(level).unwrap();
    let mut agent = playable_agent(spec);
    for p in thirty_positions() {
        match search(spec, agent.as_mut(), &p) {
            SearchOutcome::Move(mv, _, _) => assert!(
                is_legal(&p, &mv.uci()),
                "level {level}: illegal {} in {}",
                mv.uci(),
                p.to_fen()
            ),
            other => panic!("level {level}: {other:?} in {}", p.to_fen()),
        }
    }
}

#[test]
fn legal_reply_level_1() {
    legal_reply_at(1);
}
#[test]
fn legal_reply_level_2() {
    legal_reply_at(2);
}
#[test]
fn legal_reply_level_3() {
    legal_reply_at(3);
}
#[test]
fn legal_reply_level_4() {
    legal_reply_at(4);
}
#[test]
fn legal_reply_level_5() {
    legal_reply_at(5);
}
#[test]
fn legal_reply_level_6() {
    legal_reply_at(6);
}
#[test]
fn legal_reply_level_7() {
    legal_reply_at(7);
}
#[test]
fn legal_reply_level_8() {
    legal_reply_at(8);
}

#[test]
fn nnue_levels_without_network_return_error() {
    // AC-06, AC-36: levels 7 and 8 never fall back silently to the classical evaluation.
    if sf_nnue_bridge::nnue_available() {
        return;
    }
    let p = pos(MIDDLEGAME);
    for level in [7u8, 8] {
        let spec = level_spec(level).unwrap();
        let mut agent = spec.new_agent(None);
        assert_eq!(search(spec, agent.as_mut(), &p), SearchOutcome::NnueMissing);
    }
    // Classical levels are unaffected.
    let spec = level_spec(6).unwrap();
    let mut agent = spec.new_agent(None);
    assert!(matches!(search(spec, agent.as_mut(), &p), SearchOutcome::Move(..)));
}

#[test]
fn mate_in_one_levels_4_to_8() {
    // AC-06
    for fen in MATE_IN_ONE {
        let p = pos(fen);
        assert!(
            p.legal_moves().iter().any(|m| gives_mate(&p, &m.uci())),
            "test data: no mate in one in {fen}"
        );
    }
    for level in 4..=8u8 {
        let spec = level_spec(level).unwrap();
        let mut agent = playable_agent(spec);
        for fen in MATE_IN_ONE {
            let p = pos(fen);
            match search(spec, agent.as_mut(), &p) {
                SearchOutcome::Move(mv, _, _) => assert!(
                    gives_mate(&p, &mv.uci()),
                    "level {level}: {} is not mate in {fen}",
                    mv.uci()
                ),
                other => panic!("level {level}: {other:?} in {fen}"),
            }
        }
    }
}

#[test]
fn hard_limit_per_level() {
    // AC-06: no search runs longer than the level's hard limit + 200 ms.
    for spec in LEVELS.iter() {
        let mut agent = playable_agent(spec);
        for fen in [KIWIPETE, MIDDLEGAME, FENS[3]] {
            let t = Instant::now();
            let out = search(spec, agent.as_mut(), &pos(fen));
            let ms = t.elapsed().as_millis() as u64;
            assert!(matches!(out, SearchOutcome::Move(..)), "{out:?}");
            assert!(
                ms <= spec.hard_limit_ms + 200,
                "level {}: {ms} ms > {} + 200 in {fen}",
                spec.level,
                spec.hard_limit_ms
            );
        }
    }
}

#[test]
fn uncapped_search_uses_its_budget_and_stops_at_the_limit() {
    // AC-06 (engine-audit §7: the old path stopped at 5–13 % of the budget).
    let skill = SkillConfig {
        disable_nnue: true,
        no_opening_book: true,
        no_exp_book: true,
        no_syzygy: true,
        min_search_depth: 1,
        ..SkillConfig::default()
    };
    for limit in [500u64, 1_000] {
        let mut agent = MinimaxAgent::with_skill(skill);
        let t = Instant::now();
        let out = choose_move_cancellable(
            &mut agent,
            &pos(KIWIPETE),
            None,
            limit,
            &HashMap::new(),
            &[],
            no_cancel(),
        );
        let ms = t.elapsed().as_millis() as u64;
        let SearchOutcome::Move(mv, depth, nodes) = out else {
            panic!("{out:?}")
        };
        assert!(is_legal(&pos(KIWIPETE), &mv.uci()));
        assert!(depth >= 1 && nodes > 0);
        assert!(ms <= limit + 200, "{ms} ms > {limit} + 200");
        assert!(ms * 2 >= limit, "stopped after {ms} ms of {limit}");
    }
}

#[test]
fn depth_cap_is_honoured() {
    // AC-06, AC-36: with depth cap d the reported depth is <= d, and = d when time allows.
    for cap in 1..=4 {
        let skill = SkillConfig {
            disable_nnue: true,
            no_opening_book: true,
            no_exp_book: true,
            no_syzygy: true,
            quick_depth_cap: Some(cap),
            min_search_depth: 1,
            ..SkillConfig::default()
        };
        for fen in [MIDDLEGAME, FENS[11]] {
            let mut agent = MinimaxAgent::with_skill(skill);
            let out = choose_move_cancellable(
                &mut agent,
                &pos(fen),
                None,
                60_000,
                &HashMap::new(),
                &[],
                no_cancel(),
            );
            let SearchOutcome::Move(_, depth, _) = out else {
                panic!("{out:?}")
            };
            assert_eq!(depth, cap, "cap {cap} in {fen}");
        }
    }
    // The caller's depth limit is honoured below the level's cap.
    let spec = level_spec(6).unwrap();
    let mut agent = spec.new_agent(None);
    let out = choose_move_cancellable(
        agent.as_mut(),
        &pos(MIDDLEGAME),
        Some(2),
        spec.hard_limit_ms,
        &HashMap::new(),
        &[],
        no_cancel(),
    );
    let SearchOutcome::Move(_, depth, _) = out else {
        panic!("{out:?}")
    };
    assert!(depth <= 2, "depth {depth}");
}

#[test]
fn cancel_level_8_after_50_ms() {
    // AC-07: cancelled after 50 ms, returns Cancelled within 300 ms.
    let spec = level_spec(8).unwrap();
    let mut agent = playable_agent(spec);
    let cancel = no_cancel();
    let flag = Arc::clone(&cancel);
    let setter = std::thread::spawn(move || {
        std::thread::sleep(Duration::from_millis(50));
        flag.store(true, Ordering::Relaxed);
        Instant::now()
    });
    let out = spec.search(agent.as_mut(), &pos(MIDDLEGAME), &HashMap::new(), &[], cancel);
    let returned = Instant::now();
    let set_at = setter.join().unwrap();
    assert_eq!(out, SearchOutcome::Cancelled);
    let lag = returned.saturating_duration_since(set_at).as_millis();
    assert!(lag <= 300, "returned {lag} ms after cancel");
}

#[test]
fn cancel_before_start() {
    // AC-07
    let spec = level_spec(6).unwrap();
    let mut agent = spec.new_agent(None);
    let cancel = Arc::new(AtomicBool::new(true));
    let out = spec.search(agent.as_mut(), &pos(MIDDLEGAME), &HashMap::new(), &[], cancel);
    assert_eq!(out, SearchOutcome::Cancelled);
}

#[test]
fn no_move_when_game_is_over() {
    let p = pos("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1");
    let spec = level_spec(4).unwrap();
    let mut agent = spec.new_agent(None);
    assert_eq!(search(spec, agent.as_mut(), &p), SearchOutcome::NoMove);
}

#[test]
fn level_1_is_deterministic_with_a_seed() {
    // AC-36: level 1 plays random legal moves; same seed, same game.
    let spec = level_spec(1).unwrap();
    let play = |seed: u64| -> Vec<String> {
        let mut agent = spec.new_agent(Some(seed));
        let mut p = pos(START_FEN);
        let mut moves = Vec::new();
        for _ in 0..40 {
            match search(spec, agent.as_mut(), &p) {
                SearchOutcome::Move(mv, _, _) => {
                    assert!(is_legal(&p, &mv.uci()));
                    moves.push(mv.uci());
                    p.push(mv);
                }
                _ => break,
            }
        }
        moves
    };
    let a = play(12345);
    assert!(a.len() >= 10);
    assert_eq!(a, play(12345));
}

#[test]
fn v4_environment_variables_have_no_effect() {
    // The phone path (`choose_move_cancellable`) never reads V4_* variables.
    let skill = SkillConfig {
        disable_nnue: true,
        no_opening_book: true,
        no_exp_book: true,
        no_syzygy: true,
        quick_depth_cap: Some(3),
        min_search_depth: 1,
        ..SkillConfig::default()
    };
    let run = || {
        let mut agent = MinimaxAgent::with_skill(skill);
        choose_move_cancellable(
            &mut agent,
            &pos(MIDDLEGAME),
            None,
            60_000,
            &HashMap::new(),
            &[],
            no_cancel(),
        )
    };
    let before = run();
    let vars = [
        ("V4_PVS", "0"),
        ("V4_NULL_MOVE", "0"),
        ("V4_RAZORING", "0"),
        ("V4_FUTILITY", "0"),
        ("V4_IID", "0"),
        ("V4_UPCOMING_REP_EN", "0"),
        ("V4_MOVE_OVERHEAD_MS", "5000"),
        ("V4_SEARCH_INFO", "1"),
        ("V4_MATE_MODE", "1"),
        ("V4_MATE_MODE_MAX_PLY", "13"),
        ("V4_ENDGAME_TB_MATE_MODE", "0"),
    ];
    for (k, v) in vars {
        std::env::set_var(k, v);
    }
    let after = run();
    for (k, _) in vars {
        std::env::remove_var(k);
    }
    assert!(matches!(before, SearchOutcome::Move(..)), "{before:?}");
    assert_eq!(before, after, "move, depth and node count must not change");
}

/// PC note for the PR: depth reached and nodes/s per level.
/// `cargo test --release --test search_control -- --ignored --nocapture level_report`
#[test]
#[ignore]
fn level_report() {
    let fens = [START_FEN, KIWIPETE, MIDDLEGAME, FENS[11], FENS[12], FENS[13]];
    println!("| Level | Eval | Cap | Limit ms | Depth min–max | Avg ms | Avg nodes | Nodes/s |");
    println!("|-|-|-|-|-|-|-|-|");
    for spec in LEVELS.iter() {
        let mut agent = playable_agent(spec);
        let (mut dmin, mut dmax, mut ms_sum, mut nodes_sum, mut n) = (i32::MAX, 0, 0u128, 0u64, 0u64);
        for fen in fens {
            let t = Instant::now();
            let out = search(spec, agent.as_mut(), &pos(fen));
            let ms = t.elapsed().as_millis();
            if let SearchOutcome::Move(_, d, nodes) = out {
                dmin = dmin.min(d);
                dmax = dmax.max(d);
                ms_sum += ms;
                nodes_sum += nodes;
                n += 1;
            }
        }
        let eval = if spec.random {
            "random"
        } else if spec.needs_nnue && !sf_nnue_bridge::nnue_available() {
            "classical (stand-in)"
        } else if spec.needs_nnue {
            "NNUE"
        } else {
            "classical"
        };
        let nps = if ms_sum > 0 { nodes_sum as u128 * 1000 / ms_sum } else { 0 };
        println!(
            "| {} | {eval} | {:?} | {} | {dmin}–{dmax} | {} | {} | {nps} |",
            spec.level,
            spec.depth_cap,
            spec.hard_limit_ms,
            ms_sum / n.max(1) as u128,
            nodes_sum / n.max(1)
        );
    }
}
