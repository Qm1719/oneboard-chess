//! `test-strategy.md` §2.2: castling, en passant, promotion, unmake.

use oppochess::engine::position::{BB, BN, BQ, BR, WB, WK, WN, WP, WQ, WR};
use oppochess::rules::{parse_fen_strict, replay};
use oppochess::{Position, START_FEN};

/// Square index of a name such as "e4" (a1 = 0, h8 = 63).
fn sq(name: &str) -> usize {
    let b = name.as_bytes();
    (b[0] - b'a') as usize + 8 * (b[1] - b'1') as usize
}

fn pos(fen: &str) -> Position {
    parse_fen_strict(fen).unwrap_or_else(|e| panic!("{fen}: {e}"))
}

fn legal_uci(p: &Position) -> Vec<String> {
    p.legal_moves().iter().map(|m| m.uci()).collect()
}

fn is_legal(p: &Position, uci: &str) -> bool {
    p.find_move_uci(uci).is_some()
}

/// The castling field of `to_fen`.
fn rights(p: &Position) -> String {
    p.to_fen().split(' ').nth(2).unwrap().to_string()
}

const EMPTY: i8 = -1;
const CASTLE_ALL: &str = "r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1";
const CASTLE_ALL_BLACK: &str = "r3k2r/8/8/8/8/8/8/R3K2R b KQkq - 0 1";

// ---------------------------------------------------------------------------------------------
// Castling

#[test]
fn castling_four_cases() {
    // AC-04, AC-32
    let cases: [(&str, &str, &str, &str, i8, i8, &str); 4] = [
        // fen, move, king to, rook to, king, rook, rights after
        (CASTLE_ALL, "e1g1", "g1", "f1", WK, WR, "kq"),
        (CASTLE_ALL, "e1c1", "c1", "d1", WK, WR, "kq"),
        (CASTLE_ALL_BLACK, "e8g8", "g8", "f8", WK + 6, WR + 6, "KQ"),
        (CASTLE_ALL_BLACK, "e8c8", "c8", "d8", WK + 6, WR + 6, "KQ"),
    ];
    for (fen, uci, king_to, rook_to, king, rook, rights_after) in cases {
        let mut p = pos(fen);
        let mv = p.find_move_uci(uci).unwrap_or_else(|| panic!("{fen}: {uci} not legal"));
        assert!(mv.is_castle, "{fen}: {uci} not flagged as castling");
        let king_from = if p.side == 0 { "e1" } else { "e8" };
        let rook_from = match uci {
            "e1g1" => "h1",
            "e1c1" => "a1",
            "e8g8" => "h8",
            _ => "a8",
        };
        p.push(mv);
        assert_eq!(p.board[sq(king_to)], king, "{fen} {uci}: king square");
        assert_eq!(p.board[sq(rook_to)], rook, "{fen} {uci}: rook square");
        assert_eq!(p.board[sq(king_from)], EMPTY, "{fen} {uci}: king origin");
        assert_eq!(p.board[sq(rook_from)], EMPTY, "{fen} {uci}: rook origin");
        assert_eq!(rights(&p), rights_after, "{fen} {uci}: rights");
    }
}

#[test]
fn castling_refused_in_check() {
    // AC-04, AC-32
    let p = pos("4k3/8/8/8/4r3/8/8/R3K2R w KQ - 0 1");
    assert!(!is_legal(&p, "e1g1"));
    assert!(!is_legal(&p, "e1c1"));
}

#[test]
fn castling_refused_through_attacked_square() {
    // AC-04, AC-32: f1 is attacked by the rook on f4
    let p = pos("4k3/8/8/8/5r2/8/8/R3K2R w KQ - 0 1");
    assert!(!is_legal(&p, "e1g1"));
    assert!(is_legal(&p, "e1c1"));
}

#[test]
fn castling_refused_piece_between() {
    // AC-04, AC-32
    let p = pos("4k3/8/8/8/8/8/8/R3K1NR w KQ - 0 1");
    assert!(!is_legal(&p, "e1g1"));
    assert!(is_legal(&p, "e1c1"));
    let p = pos("4k3/8/8/8/8/8/8/RN2K2R w KQ - 0 1");
    assert!(!is_legal(&p, "e1c1"), "b1 occupied");
    assert!(is_legal(&p, "e1g1"));
}

#[test]
fn castling_refused_after_king_moved_and_came_back() {
    // AC-04, AC-32
    let r = replay(CASTLE_ALL, &["e1e2", "e8e7", "e2e1", "e7e8"]).unwrap();
    assert_eq!(r.pos.to_fen(), "r3k2r/8/8/8/8/8/8/R3K2R w - - 4 3");
    assert!(!is_legal(&r.pos, "e1g1"));
    assert!(!is_legal(&r.pos, "e1c1"));
}

#[test]
fn castling_refused_after_rook_captured_on_home_square() {
    // AC-04, AC-32
    let r = replay("r3k2r/8/8/8/8/8/1B6/R3K2R w KQkq - 0 1", &["b2h8"]).unwrap();
    assert_eq!(r.pos.to_fen(), "r3k2B/8/8/8/8/8/8/R3K2R b KQq - 0 1");
    assert!(!is_legal(&r.pos, "e8g8"));
    assert!(is_legal(&r.pos, "e8c8"));
}

#[test]
fn castling_allowed_queenside_with_b1_attacked() {
    // AC-04, AC-32: only the king's path matters
    let p = pos("4k3/8/8/8/8/8/1r6/R3K2R w KQ - 0 1");
    assert!(is_legal(&p, "e1c1"));
    assert!(is_legal(&p, "e1g1"));
}

// ---------------------------------------------------------------------------------------------
// En passant

#[test]
fn en_passant_only_right_after_double_step() {
    // AC-04, AC-32
    let r = replay(START_FEN, &["e2e4", "a7a6", "e4e5", "d7d5"]).unwrap();
    assert!(is_legal(&r.pos, "e5d6"));
    let r = replay(START_FEN, &["e2e4", "a7a6", "e4e5", "d7d5", "g1f3", "h7h6"]).unwrap();
    assert!(!is_legal(&r.pos, "e5d6"), "en passant still offered one move later");
}

#[test]
fn en_passant_removes_captured_pawn() {
    // AC-04, AC-32
    let mut p = pos("rnbqkbnr/ppp1pppp/8/3pP3/8/8/PPPP1PPP/RNBQKBNR w KQkq d6 0 3");
    let mv = p.find_move_uci("e5d6").expect("e5d6 legal");
    assert!(mv.is_ep);
    p.push(mv);
    assert_eq!(p.board[sq("d6")], WP);
    assert_eq!(p.board[sq("d5")], EMPTY, "captured pawn still on d5");
    assert_eq!(p.board[sq("e5")], EMPTY);

    // Black side.
    let mut p = pos("8/8/4k3/8/2pP4/8/8/4K3 b - d3 0 1");
    let mv = p.find_move_uci("c4d3").expect("c4d3 legal");
    assert!(mv.is_ep);
    p.push(mv);
    assert_eq!(p.board[sq("d3")], WP + 6);
    assert_eq!(p.board[sq("d4")], EMPTY, "captured pawn still on d4");
}

#[test]
fn en_passant_refused_when_it_exposes_own_king() {
    // AC-04, AC-32
    let p = pos("8/8/8/K2pP2r/8/8/8/7k w - d6 0 1");
    assert!(!is_legal(&p, "e5d6"), "legal: {:?}", legal_uci(&p));
}

// ---------------------------------------------------------------------------------------------
// Promotion

fn promotion_case(fen: &str, from_to: &[&str], pieces: [i8; 4]) {
    let p = pos(fen);
    let letters = ['n', 'b', 'r', 'q'];
    for ft in from_to {
        let generated: Vec<String> = legal_uci(&p).into_iter().filter(|u| u.starts_with(ft)).collect();
        assert_eq!(generated.len(), 4, "{fen}: {ft} generated {generated:?}");
        for (letter, piece) in letters.iter().zip(pieces) {
            let uci = format!("{ft}{letter}");
            let mut q = p.clone();
            let mv = q.find_move_uci(&uci).unwrap_or_else(|| panic!("{fen}: {uci} not legal"));
            q.push(mv);
            assert_eq!(q.board[sq(&ft[2..4])], piece, "{fen}: {uci} placed the wrong piece");
            assert_eq!(q.board[sq(&ft[0..2])], EMPTY);
        }
    }
}

#[test]
fn promotion_four_moves_and_chosen_piece() {
    // AC-04, AC-32: push b7b8 and capture b7a8 (white), push g2g1 and capture g2h1 (black)
    promotion_case("n3k3/1P6/8/8/8/8/8/4K3 w - - 0 1", &["b7b8", "b7a8"], [WN, WB, WR, WQ]);
    promotion_case("4k3/8/8/8/8/8/6p1/4K2R b K - 0 1", &["g2g1", "g2h1"], [BN, BB, BR, BQ]);
}

// ---------------------------------------------------------------------------------------------
// Unmake

const MIXED: [&str; 20] = [
    "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
    "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1",
    "8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1",
    "r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1",
    "rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8",
    "r4rk1/1pp1qppp/p1np1n2/2b1p1B1/2B1P1b1/P1NP1N2/1PP1QPPP/R4RK1 w - - 0 10",
    "8/8/8/K2pP2r/8/8/8/7k w - d6 0 1",
    "rnbqkbnr/ppp1p1pp/8/3pPp2/8/8/PPPP1PPP/RNBQKBNR w KQkq f6 0 3",
    "rnbqkbnr/pppp1ppp/8/8/3Pp3/8/PPP1PPPP/RNBQKBNR b KQkq d3 0 2",
    "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1",
    "8/8/4k3/8/2pP4/8/8/4K3 b - d3 0 1",
    "r3k2r/8/8/8/8/8/8/R3K2R b Kq - 5 30",
    "r3k3/1p3p2/8/8/8/8/1P3P2/R3K3 b Qq - 0 1",
    "n3k3/1P6/8/8/8/8/8/4K3 w - - 0 1",
    "4k3/8/8/8/8/8/6p1/4K2R b K - 0 1",
    "4k3/8/8/8/8/8/8/4K3 w - - 0 1",
    "6k1/5ppp/8/8/8/8/5PPP/3R2K1 w - - 0 1",
    "r1bqkb1r/pppp1ppp/2n2n2/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR w KQkq - 4 4",
    "8/2P5/8/8/8/8/5k1p/K7 w - - 0 1",
    "3qk3/8/8/8/8/8/8/3QK3 w - - 0 1",
];

#[test]
fn unmake_restores_key_fen_and_board() {
    // AC-32
    for fen in MIXED {
        let mut p = pos(fen);
        let (key, board, bb) = (p.key, p.board, p.bb);
        for mv in p.legal_moves() {
            let u = p.push(mv);
            p.pop(u);
            let uci = mv.uci();
            assert_eq!(p.key, key, "{fen}: key after {uci}");
            assert_eq!(p.to_fen(), fen, "{fen}: fen after {uci}");
            assert_eq!(p.board, board, "{fen}: board after {uci}");
            assert_eq!(p.bb, bb, "{fen}: bitboards after {uci}");
        }
    }
}
