//! `test-strategy.md` §2.3: game endings through `rules::status`.

use oppochess::rules::{parse_fen_strict, replay, status, GameStatus};
use oppochess::START_FEN;

fn status_after(fen: &str, moves: &[&str]) -> GameStatus {
    let r = replay(fen, moves).unwrap_or_else(|e| panic!("{fen} {moves:?}: {e}"));
    status(&r.pos, &r.keys)
}

fn status_of(fen: &str) -> GameStatus {
    let p = parse_fen_strict(fen).unwrap_or_else(|e| panic!("{fen}: {e}"));
    status(&p, &[])
}

#[test]
fn checkmate_fools_mate() {
    // AC-05, AC-32
    let r = replay(START_FEN, &["f2f3", "e7e5", "g2g4", "d8h4"]).unwrap();
    assert_eq!(status(&r.pos, &r.keys), GameStatus::Checkmate);
    assert_eq!(r.pos.legal_moves().len(), 0);
}

#[test]
fn checkmate_back_rank() {
    // AC-05, AC-32
    let r = replay("6k1/5ppp/8/8/8/8/8/3R2K1 w - - 0 1", &["d1d8"]).unwrap();
    assert_eq!(status(&r.pos, &r.keys), GameStatus::Checkmate);
    assert_eq!(r.pos.legal_moves().len(), 0);
}

#[test]
fn stalemate() {
    // AC-05, AC-32
    assert_eq!(status_of("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1"), GameStatus::Stalemate);
}

#[test]
fn threefold_exactly_on_third_occurrence() {
    // AC-05, AC-32
    let shuffle = ["g1f3", "g8f6", "f3g1", "f6g8", "g1f3", "g8f6", "f3g1", "f6g8"];
    for plies in 0..shuffle.len() {
        assert_eq!(
            status_after(START_FEN, &shuffle[..plies]),
            GameStatus::Ongoing,
            "after {plies} plies"
        );
    }
    assert_eq!(status_after(START_FEN, &shuffle), GameStatus::DrawRepetition);
}

#[test]
fn repetition_counts_castling_rights() {
    // AC-05, AC-32: the start placement occurs three times, but the first time with KQkq
    let fen = "r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1";
    let line = ["e1f1", "e8f8", "f1e1", "f8e8", "e1f1", "e8f8", "f1e1", "f8e8"];
    let r = replay(fen, &line).unwrap();
    assert_ne!(r.keys[0], r.keys[4], "different rights must give different keys");
    assert_eq!(r.keys[4], r.keys[8]);
    assert_eq!(status(&r.pos, &r.keys), GameStatus::Ongoing);
}

#[test]
fn repetition_ignores_unusable_en_passant_w09() {
    // AC-05, AC-32: after e2e4 no black pawn can take en passant
    let line = ["e2e4", "g8f6", "g1f3", "f6g8", "f3g1", "g8f6", "g1f3", "f6g8", "f3g1"];
    let r = replay(START_FEN, &line).unwrap();
    assert_eq!(r.keys[1], r.keys[5]);
    assert_eq!(r.keys[5], r.keys[9]);
    assert_eq!(status_after(START_FEN, &line[..5]), GameStatus::Ongoing);
    assert_eq!(status(&r.pos, &r.keys), GameStatus::DrawRepetition);
}

#[test]
fn repetition_keeps_usable_en_passant_w09() {
    // AC-05, AC-32: after e2e4 the pawn on d4 can take en passant, so the position differs
    let r = replay("4k3/8/8/8/3p4/8/4P3/4K3 w - - 0 1", &["e2e4", "e8e7", "e1e2", "e7e8", "e2e1"]).unwrap();
    assert_eq!(r.pos.to_fen().split(' ').next(), Some("4k3/8/8/8/3pP3/8/8/4K3"));
    assert_ne!(r.keys[1], r.keys[5]);
}

#[test]
fn fifty_move_at_clock_100() {
    // AC-05, AC-32
    let fen = "4k3/8/8/8/8/8/8/R3K3 w - - 99 80";
    assert_eq!(status_of(fen), GameStatus::Ongoing);
    let r = replay(fen, &["a1a2"]).unwrap();
    assert_eq!(r.pos.halfmove, 100);
    assert_eq!(status(&r.pos, &r.keys), GameStatus::DrawFiftyMove);
}

#[test]
fn fifty_move_reset_by_capture_and_pawn_move() {
    // AC-05, AC-32
    let r = replay("4k3/p7/8/8/8/8/r7/R3K3 w - - 99 80", &["a1a2"]).unwrap();
    assert_eq!(r.pos.halfmove, 0);
    assert_eq!(status(&r.pos, &r.keys), GameStatus::Ongoing);
    let r = replay("4k3/8/8/8/8/8/P7/R3K3 w - - 99 80", &["a2a3"]).unwrap();
    assert_eq!(r.pos.halfmove, 0);
    assert_eq!(status(&r.pos, &r.keys), GameStatus::Ongoing);
}

#[test]
fn mate_at_clock_100_is_checkmate() {
    // AC-05, AC-32
    let r = replay("6k1/5ppp/8/8/8/8/8/3R2K1 w - - 99 80", &["d1d8"]).unwrap();
    assert_eq!(r.pos.halfmove, 100);
    assert_eq!(status(&r.pos, &r.keys), GameStatus::Checkmate);
}

#[test]
fn insufficient_material() {
    // AC-05, AC-32
    let draws = [
        ("4k3/8/8/8/8/8/8/4K3 w - - 0 1", "K v K"),
        ("4k3/8/8/8/8/8/8/1N2K3 w - - 0 1", "K+N v K"),
        ("4k1n1/8/8/8/8/8/8/4K3 w - - 0 1", "K v K+N"),
        ("4k3/8/8/8/8/8/8/2B1K3 w - - 0 1", "K+B v K"),
        ("4kb2/8/8/8/8/8/8/2B1K3 w - - 0 1", "K+B v K+B, both dark"),
        ("2b1k3/8/8/8/8/8/8/4KB2 w - - 0 1", "K+B v K+B, both light"),
    ];
    for (fen, name) in draws {
        assert_eq!(status_of(fen), GameStatus::DrawInsufficientMaterial, "{name}: {fen}");
    }
    let ongoing = [
        ("2b1k3/8/8/8/8/8/8/2B1K3 w - - 0 1", "K+B v K+B, opposite colours"),
        ("4k3/8/8/8/8/8/8/1N2KN2 w - - 0 1", "K+N+N v K"),
        ("4k3/8/8/8/8/8/4P3/4K3 w - - 0 1", "K+P v K"),
    ];
    for (fen, name) in ongoing {
        assert_eq!(status_of(fen), GameStatus::Ongoing, "{name}: {fen}");
    }
}

#[test]
fn checkmate_has_priority_over_fifty_move() {
    // AC-05, AC-32
    assert_eq!(status_of("R5k1/5ppp/8/8/8/8/8/6K1 b - - 100 80"), GameStatus::Checkmate);
}
