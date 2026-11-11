//! `test-strategy.md` §2.7: 200 seeded random playouts of up to 300 plies from the start.
//!
//! After every move: no panic; `to_fen` -> `parse_fen_strict` gives the same key; no legal moves
//! exactly when the status is checkmate or stalemate; never `Ongoing` at a halfmove clock >= 100.
//! A game stops when its status is no longer `Ongoing`.

use oppochess::rules::{parse_fen_strict, repetition_key, status, GameStatus};
use oppochess::START_FEN;
use rand::rngs::StdRng;
use rand::{Rng, SeedableRng};

const GAMES: usize = 200;
const MAX_PLIES: usize = 300;
const SEED: u64 = 0x0B0A_4D_C4E5;

#[test]
fn random_playouts() {
    // AC-32
    let mut rng = StdRng::seed_from_u64(SEED);
    for game in 0..GAMES {
        let mut pos = parse_fen_strict(START_FEN).unwrap();
        let mut keys = vec![repetition_key(&pos)];
        let mut line: Vec<String> = Vec::new();
        for _ in 0..MAX_PLIES {
            let moves = pos.legal_moves();
            let mv = moves[rng.gen_range(0..moves.len())];
            line.push(mv.uci());
            pos.push(mv);
            keys.push(repetition_key(&pos));

            let fen = pos.to_fen();
            let ctx = || format!("game {game}, fen {fen}, moves {}", line.join(" "));
            let reparsed = parse_fen_strict(&fen).unwrap_or_else(|e| panic!("{e}: {}", ctx()));
            assert_eq!(reparsed.key, pos.key, "key differs after FEN round trip: {}", ctx());

            let st = status(&pos, &keys);
            let no_moves = pos.legal_moves().is_empty();
            let mate_or_stalemate = matches!(st, GameStatus::Checkmate | GameStatus::Stalemate);
            assert_eq!(no_moves, mate_or_stalemate, "status {st:?}: {}", ctx());
            if pos.halfmove >= 100 {
                assert_ne!(st, GameStatus::Ongoing, "clock {}: {}", pos.halfmove, ctx());
            }
            if st != GameStatus::Ongoing {
                break;
            }
        }
    }
}
