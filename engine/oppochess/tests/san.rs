//! `test-strategy.md` §2.5: SAN for single moves (36 cases).

use oppochess::rules::{parse_fen_strict, san};

const START: &str = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";
const OPEN_GAME: &str = "rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq e6 0 2";
const TWO_KNIGHTS: &str = "rnbqkbnr/pppppppp/8/8/8/5N2/PPP1PPPP/RNBQKB1R w KQkq - 0 1";
const THREE_QUEENS: &str = "8/k7/8/8/4Q2Q/8/8/K6Q w - - 0 1";
const CASTLE_W: &str = "r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1";
const CASTLE_B: &str = "r3k2r/8/8/8/8/8/8/R3K2R b KQkq - 0 1";
const PROMO: &str = "8/4P3/8/8/8/8/k7/4K3 w - - 0 1";
const BLACK_PROMO: &str = "4k3/8/8/8/8/8/6p1/4K2R b K - 0 1";

const CASES: &[(&str, &str, &str)] = &[
    // pawn pushes and captures
    (START, "e2e4", "e4"),
    ("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1", "d7d5", "d5"),
    ("rnbqkbnr/ppp1pppp/8/3p4/4P3/8/PPPP1PPP/RNBQKBNR w KQkq d6 0 2", "e4d5", "exd5"),
    ("rnbqkbnr/pppp1ppp/8/4p3/3P4/8/PPP1PPPP/RNBQKBNR b KQkq d3 0 2", "e5d4", "exd4"),
    // en passant
    ("rnbqkbnr/ppp1pppp/8/3pP3/8/8/PPPP1PPP/RNBQKBNR w KQkq d6 0 3", "e5d6", "exd6"),
    // piece moves and captures
    (START, "g1f3", "Nf3"),
    (OPEN_GAME, "f1c4", "Bc4"),
    (OPEN_GAME, "d1h5", "Qh5"),
    (OPEN_GAME, "e1e2", "Ke2"),
    ("rnbqkbnr/pppp1ppp/8/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq - 1 2", "f3e5", "Nxe5"),
    // disambiguation by file
    (TWO_KNIGHTS, "b1d2", "Nbd2"),
    (TWO_KNIGHTS, "f3d2", "Nfd2"),
    ("rn2k3/8/5n2/8/8/8/8/4K3 b - - 0 1", "b8d7", "Nbd7"),
    ("4k3/8/8/8/R2p3R/8/8/4K3 w - - 0 1", "a4d4", "Raxd4"),
    // disambiguation by rank
    ("4k3/8/8/R7/8/8/8/R3K3 w - - 0 1", "a1a3", "R1a3"),
    ("4k3/8/8/R7/8/8/8/R3K3 w - - 0 1", "a5a3", "R5a3"),
    ("4k3/8/8/6N1/8/8/8/4K1N1 w - - 0 1", "g1f3", "N1f3"),
    (THREE_QUEENS, "h1e1", "Q1e1"),
    // disambiguation by both, and by file among three
    (THREE_QUEENS, "h4e1", "Qh4e1"),
    (THREE_QUEENS, "e4e1", "Qee1"),
    // castling
    (CASTLE_W, "e1g1", "O-O"),
    (CASTLE_W, "e1c1", "O-O-O"),
    (CASTLE_B, "e8g8", "O-O"),
    (CASTLE_B, "e8c8", "O-O-O"),
    // promotion without capture
    (PROMO, "e7e8q", "e8=Q"),
    (PROMO, "e7e8r", "e8=R"),
    (PROMO, "e7e8b", "e8=B"),
    (PROMO, "e7e8n", "e8=N"),
    // promotion with capture
    ("4r3/3P4/8/8/8/8/k7/7K w - - 0 1", "d7e8n", "dxe8=N"),
    (BLACK_PROMO, "g2h1n", "gxh1=N"),
    // check
    ("rnbqkbnr/ppp2ppp/8/3pp3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq d6 0 3", "f1b5", "Bb5+"),
    ("7k/4P3/8/8/8/8/8/4K3 w - - 0 1", "e7e8q", "e8=Q+"),
    ("4r1k1/3P4/8/8/8/8/8/K7 w - - 0 1", "d7e8q", "dxe8=Q+"),
    (BLACK_PROMO, "g2g1q", "g1=Q+"),
    // mate
    ("rnbqkbnr/pppp1ppp/8/4p3/6P1/5P2/PPPPP2P/RNBQKBNR b KQkq g3 0 2", "d8h4", "Qh4#"),
    ("6k1/5ppp/8/8/8/8/8/3R2K1 w - - 0 1", "d1d8", "Rd8#"),
];

#[test]
fn san_cases() {
    // AC-09, AC-32
    assert!(CASES.len() >= 25);
    for (fen, uci, expected) in CASES {
        let p = parse_fen_strict(fen).unwrap_or_else(|e| panic!("{fen}: {e}"));
        let mv = p.find_move_uci(uci).unwrap_or_else(|| panic!("{fen}: {uci} not legal"));
        assert_eq!(san(&p, mv), *expected, "{fen}: {uci}");
    }
}
