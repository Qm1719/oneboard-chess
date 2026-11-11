//! `test-strategy.md` §2.1: perft with the published node counts (Chess Programming Wiki,
//! "Perft Results"). After each run the Zobrist key and the FEN must be unchanged.

use oppochess::rules::{parse_fen_strict, perft};

const START: &str = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";
const KIWIPETE: &str = "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1";
const POS3: &str = "8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1";
const POS4: &str = "r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1";
const POS5: &str = "rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8";
const POS6: &str = "r4rk1/1pp1qppp/p1np1n2/2b1p1B1/2B1P1b1/P1NP1N2/1PP1QPPP/R4RK1 w - - 0 10";

fn check(fen: &str, depth: u32, expected: u64) {
    let mut pos = parse_fen_strict(fen).unwrap_or_else(|e| panic!("{fen}: {e}"));
    let key = pos.key;
    let nodes = perft(&mut pos, depth);
    assert_eq!(nodes, expected, "perft({fen}, {depth})");
    assert_eq!(pos.key, key, "key changed after perft({fen}, {depth})");
    assert_eq!(pos.to_fen(), fen, "fen changed after perft({fen}, {depth})");
}

#[test]
fn start_depth_3() {
    // AC-32
    check(START, 3, 8_902);
}

#[test]
fn start_depth_4() {
    // AC-32
    check(START, 4, 197_281);
}

#[test]
fn start_depth_5() {
    // AC-32
    check(START, 5, 4_865_609);
}

#[test]
fn kiwipete_depth_2() {
    // AC-32
    check(KIWIPETE, 2, 2_039);
}

#[test]
fn kiwipete_depth_3() {
    // AC-32
    check(KIWIPETE, 3, 97_862);
}

#[test]
fn kiwipete_depth_4() {
    // AC-32
    check(KIWIPETE, 4, 4_085_603);
}

#[test]
fn position3_depth_5() {
    // AC-32
    check(POS3, 5, 674_624);
}

#[test]
fn position4_depth_4() {
    // AC-32
    check(POS4, 4, 422_333);
}

#[test]
fn position5_depth_3() {
    // AC-32
    check(POS5, 3, 62_379);
}

#[test]
fn position5_depth_4() {
    // AC-32
    check(POS5, 4, 2_103_487);
}

#[test]
fn position6_depth_3() {
    // AC-32
    check(POS6, 3, 89_890);
}

#[test]
fn position6_depth_4() {
    // AC-32
    check(POS6, 4, 3_894_594);
}

#[test]
#[ignore = "slow: run with `cargo test -- --ignored`"]
fn start_depth_6() {
    // AC-32
    check(START, 6, 119_060_324);
}
