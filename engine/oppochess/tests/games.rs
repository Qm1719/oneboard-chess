//! `test-strategy.md` §2.6: three scripted games through `rules::replay`.
//!
//! Together they contain: O-O and O-O-O for both colours, en passant, a promotion to a queen and
//! an under-promotion, a checkmate, a threefold repetition and a fifty-move draw.

use oppochess::rules::{replay, status, GameStatus};
use oppochess::START_FEN;

struct Game {
    name: &'static str,
    start: &'static str,
    uci: &'static str,
    san: &'static str,
    final_fen: &'static str,
    final_status: GameStatus,
}

fn play(g: &Game) {
    let moves: Vec<&str> = g.uci.split_whitespace().collect();
    let r = replay(g.start, &moves).unwrap_or_else(|e| panic!("{}: {e}", g.name));
    let expected_san: Vec<&str> = g.san.split_whitespace().collect();
    assert_eq!(r.sans, expected_san, "{}: SAN", g.name);
    assert_eq!(r.pos.to_fen(), g.final_fen, "{}: final FEN", g.name);
    assert_eq!(status(&r.pos, &r.keys), g.final_status, "{}: final status", g.name);
    // The game ends on the last move, not before.
    for n in 0..moves.len() {
        let p = replay(g.start, &moves[..n]).unwrap();
        assert_eq!(status(&p.pos, &p.keys), GameStatus::Ongoing, "{}: ended early after {n} plies", g.name);
    }
}

#[test]
fn game1_en_passant_kingside_castling_checkmate() {
    // AC-04, AC-05, AC-09, AC-32
    play(&Game {
        name: "game 1",
        start: START_FEN,
        uci: "e2e4 g8f6 e4e5 d7d5 e5d6 e7e6 d6c7 d8c7 g1f3 f8e7 f1d3 e8g8 e1g1 f6d5 f3g5 a7a6 d1h5 b7b6 h5h7",
        san: "e4 Nf6 e5 d5 exd6 e6 dxc7 Qxc7 Nf3 Be7 Bd3 O-O O-O Nd5 Ng5 a6 Qh5 b6 Qxh7#",
        final_fen: "rnb2rk1/2q1bppQ/pp2p3/3n2N1/8/3B4/PPPP1PPP/RNB2RK1 b - - 0 10",
        final_status: GameStatus::Checkmate,
    });
}

#[test]
fn game2_promotions_queenside_castling_threefold() {
    // AC-04, AC-05, AC-09, AC-32
    play(&Game {
        name: "game 2",
        start: START_FEN,
        uci: "h2h4 f7f5 h4h5 f5f4 h5h6 f4f3 h6g7 f3g2 g7h8q g2h1n b1c3 b8c6 d2d3 d7d6 c1e3 c8e6 \
              d1d2 d8d7 e1c1 e8c8 g1f3 g8f6 f3g1 f6g8 g1f3 g8f6 f3g1 f6g8",
        san: "h4 f5 h5 f4 h6 f3 hxg7 fxg2 gxh8=Q gxh1=N Nc3 Nc6 d3 d6 Be3 Be6 \
              Qd2 Qd7 O-O-O O-O-O Nf3 Nf6 Ng1 Ng8 Nf3 Nf6 Ng1 Ng8",
        final_fen: "2kr1bnQ/pppqp2p/2npb3/8/8/2NPB3/PPPQPP2/2KR1BNn w - - 14 15",
        final_status: GameStatus::DrawRepetition,
    });
}

#[test]
fn game3_fifty_move_draw() {
    // AC-05, AC-09, AC-32
    play(&Game {
        name: "game 3",
        start: "4k3/8/8/8/8/8/8/R3K3 w - - 96 70",
        uci: "a1a2 e8e7 a2a1 e7e8",
        san: "Ra2 Ke7 Ra1 Ke8",
        final_fen: "4k3/8/8/8/8/8/8/R3K3 w - - 100 72",
        final_status: GameStatus::DrawFiftyMove,
    });
}
