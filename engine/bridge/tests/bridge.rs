//! `test-strategy.md` §2.10: bridge crate, host build (T05).
//! Response format of `api.md` §2.1, a finished game, each error code reachable in this build,
//! and a forced panic.

use std::collections::HashMap;
use std::sync::Mutex;
use std::thread;
use std::time::Duration;

use oneboard_engine::{best_move_str, guarded, perft, snapshot_str, stop};
#[cfg(not(feature = "nnue"))]
use oneboard_engine::{init_nnue_str, version_str};

const START: &str = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";
const KIWIPETE: &str = "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1";

/// `best_move_str` allows one search per process; tests that search take this lock.
static SEARCH_LOCK: Mutex<()> = Mutex::new(());

fn lock() -> std::sync::MutexGuard<'static, ()> {
    SEARCH_LOCK.lock().unwrap_or_else(|e| e.into_inner())
}

/// First line, then the `key=value` lines.
fn parse(resp: &str) -> (String, HashMap<String, String>) {
    let mut lines = resp.lines();
    let head = lines.next().unwrap_or("").to_string();
    let map = lines
        .filter_map(|l| l.split_once('='))
        .map(|(k, v)| (k.to_string(), v.to_string()))
        .collect();
    (head, map)
}

fn assert_err(resp: &str, code: &str) -> HashMap<String, String> {
    let (head, map) = parse(resp);
    assert_eq!(head, "err", "response: {resp}");
    assert_eq!(map.get("code").map(String::as_str), Some(code), "response: {resp}");
    map
}

/// `san:flags` of `uci` in the `legal` list of a snapshot.
fn legal_entry(resp: &str, uci: &str) -> Option<String> {
    let (_, map) = parse(resp);
    map["legal"]
        .split(' ')
        .find_map(|e| e.strip_prefix(&format!("{uci}:")).map(str::to_string))
}

#[test]
fn snapshot_normal_position_matches_api_example() {
    // AC-35 (bridge format), api.md §2.1
    let resp = snapshot_str(START, "e2e4 e7e5");
    let (head, m) = parse(&resp);
    assert_eq!(head, "ok");
    assert_eq!(m["fen"], "rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2");
    assert_eq!(m["stm"], "w");
    assert_eq!(m["check"], "0");
    assert_eq!(m["status"], "ongoing");
    assert_eq!(m["halfmove"], "0");
    assert_eq!(m["board"], "RNBQKBNRPPPP.PPP............P.......p...........pppp.ppprnbqkbnr");
    assert_eq!(m["last"], "e7e5");
    assert_eq!(m["san"], "e4 e5");
    assert_eq!(m["legal"].split(' ').count(), 29);
    assert_eq!(legal_entry(&resp, "g1f3").as_deref(), Some("Nf3:-"));
    assert_eq!(legal_entry(&resp, "e1e2").as_deref(), Some("Ke2:-"));
}

#[test]
fn snapshot_start_position_has_no_moves() {
    // AC-35
    let (head, m) = parse(&snapshot_str(START, ""));
    assert_eq!(head, "ok");
    assert_eq!(m["last"], "-");
    assert_eq!(m["san"], "");
    assert_eq!(m["legal"].split(' ').count(), 20);
}

#[test]
fn snapshot_finished_game() {
    // AC-35: fool's mate, no legal moves listed
    let (head, m) = parse(&snapshot_str(START, "f2f3 e7e5 g2g4 d8h4"));
    assert_eq!(head, "ok");
    assert_eq!(m["status"], "checkmate");
    assert_eq!(m["check"], "1");
    assert_eq!(m["legal"], "");
    assert_eq!(m["san"], "f3 e5 g4 Qh4#");
}

#[test]
fn snapshot_move_flags() {
    // AC-35: en passant is a capture (FIDE), so its flags are `xe`
    let ep = snapshot_str(START, "e2e4 a7a6 e4e5 d7d5");
    assert_eq!(legal_entry(&ep, "e5d6").as_deref(), Some("exd6:xe"));
    // The ep square stays in the FEN when the capture is legal.
    assert_eq!(parse(&ep).1["fen"], "rnbqkbnr/1pp1pppp/p7/3pP3/8/8/PPPP1PPP/RNBQKBNR w KQkq d6 0 3");
    let castle = snapshot_str("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1", "");
    assert!(legal_entry(&castle, "e1g1").unwrap().ends_with(":c"));
    assert!(legal_entry(&castle, "e1c1").unwrap().ends_with(":c"));
    let promo = snapshot_str("1n5k/P7/8/8/8/8/8/K7 w - - 0 1", "");
    assert!(legal_entry(&promo, "a7a8q").unwrap().ends_with(":p"));
    assert!(legal_entry(&promo, "a7b8n").unwrap().ends_with(":xp"));
}

#[test]
fn error_bad_fen() {
    // AC-29
    let m = assert_err(&snapshot_str("not a fen", ""), "bad_fen");
    assert!(m.contains_key("msg"));
    assert_err(&best_move_str("8/8/8/8/8/8/8/8 w - - 0 1", "", 3, 1), "bad_fen");
}

#[test]
fn error_illegal_move_gives_index() {
    // AC-29
    let m = assert_err(&snapshot_str(START, "e2e4 e7e5 e4e5"), "illegal_move");
    assert_eq!(m["index"], "2");
    let m = assert_err(&best_move_str(START, "e1g1", 3, 1), "illegal_move");
    assert_eq!(m["index"], "0");
}

#[test]
fn error_no_move_when_game_over() {
    // AC-29
    let _l = lock();
    assert_err(&best_move_str(START, "f2f3 e7e5 g2g4 d8h4", 3, 1), "no_move");
}

#[test]
fn error_bad_level() {
    // AC-29 (CHANGELOG: bad_level)
    assert_err(&best_move_str(START, "", 0, 1), "bad_level");
    assert_err(&best_move_str(START, "", 9, 1), "bad_level");
}

#[test]
#[cfg(not(feature = "nnue"))]
fn error_nnue_missing_and_not_built() {
    // AC-29: levels 7-8 never fall back to the classical evaluation
    let _l = lock();
    assert_err(&best_move_str(START, "e2e4", 7, 1), "nnue_missing");
    assert_err(&best_move_str(START, "e2e4", 8, 1), "nnue_missing");
    assert_err(&init_nnue_str("/nonexistent/nn.nnue"), "nnue_not_built");
    assert_eq!(version_str(), format!("engine={} nnue_built=0 nnue_loaded=0", env!("CARGO_PKG_VERSION")));
}

#[test]
fn best_move_levels_1_to_6_return_a_legal_move() {
    // AC-35
    let _l = lock();
    for level in 1..=6 {
        let resp = best_move_str(START, "e2e4 e7e5", level, 100 + level as i64);
        let (head, m) = parse(&resp);
        assert_eq!(head, "ok", "level {level}: {resp}");
        for key in ["depth", "nodes", "ms"] {
            assert!(m[key].parse::<u64>().is_ok(), "level {level}: {resp}");
        }
        let snap = snapshot_str(START, &format!("e2e4 e7e5 {}", m["move"]));
        assert_eq!(parse(&snap).0, "ok", "level {level} played {}", m["move"]);
    }
}

#[test]
fn busy_then_cancelled() {
    // AC-29: one search at a time; stop() cancels the running one
    let _l = lock();
    let worker = thread::spawn(|| best_move_str(KIWIPETE, "", 6, 7));
    thread::sleep(Duration::from_millis(50));
    assert_err(&best_move_str(START, "", 3, 8), "busy");
    stop(7);
    assert_err(&worker.join().unwrap(), "cancelled");
    // The slot is free again.
    assert_eq!(parse(&best_move_str(START, "", 2, 9)).0, "ok");
}

#[test]
fn stop_before_start_cancels() {
    // AC-29
    let _l = lock();
    stop(42);
    assert_err(&best_move_str(KIWIPETE, "", 5, 42), "cancelled");
}

#[test]
fn panic_becomes_err_panic() {
    // AC-29, R-09
    let m = assert_err(&guarded(|| panic!("forced\npanic")), "panic");
    assert_eq!(m["msg"], "forced panic");
}

#[test]
fn perft_through_bridge() {
    // AC-33 (bridge part)
    assert_eq!(perft(START, 3), 8_902);
    assert_eq!(perft(KIWIPETE, 2), 2_039);
    assert_eq!(perft("bad", 2), -1);
    assert_eq!(perft(START, -1), -1);
}
