//! Game rules on top of `Position`: strict FEN, game status, SAN, perft, replay (T02, `api.md` §1).
//!
//! Nothing in this module panics on any input string: `parse_fen_strict` validates the text
//! before `Position::from_fen` sees it, and `replay` only pushes moves taken from `legal_moves`.
//!
//! W-09: `Position::key` folds in the en passant file after every double pawn step, even when no
//! capture is possible. The search keeps using that key unchanged. For game-level repetition this
//! module uses `repetition_key`, which drops the en passant file unless an en passant capture is
//! legal, so FIDE-equal positions compare equal.

use std::fmt;

use crate::engine::bitboard::{file_of, rank_of};
use crate::engine::position::{type_of, Move, Position, BB, BK, BLACK, BN, BP, WB, WHITE, WK, WN, WP};
use crate::engine::zobrist::Z_EPFILE;

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum GameStatus {
    Ongoing,
    Checkmate,
    Stalemate,
    DrawRepetition,
    DrawFiftyMove,
    DrawInsufficientMaterial,
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub enum FenError {
    /// Not exactly six space-separated fields.
    FieldCount,
    /// Not exactly eight ranks.
    RankCount,
    /// A rank that does not sum to eight squares, or contains an unknown character.
    BadRank { rank: u8 },
    /// Side to move other than `w` or `b`.
    BadSide,
    /// Not exactly one king of each colour.
    KingCount,
    /// A pawn on rank 1 or rank 8.
    PawnOnBackRank,
    /// The side that is not to move is in check.
    OpponentInCheck,
    /// Castling field is not `-` or a set of distinct `KQkq` letters.
    BadCastlingField,
    /// A castling right without the king and that rook on their home squares.
    CastlingWithoutPieces,
    /// En passant square not on rank 6 (white to move) or 3 (black to move), not behind an
    /// enemy pawn, or with the passed-over or origin square occupied.
    BadEnPassant,
    /// Halfmove clock or fullmove number is not a number in range.
    BadCounter,
}

impl fmt::Display for FenError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            FenError::FieldCount => write!(f, "fen must have six fields"),
            FenError::RankCount => write!(f, "fen must have eight ranks"),
            FenError::BadRank { rank } => write!(f, "rank {rank} is malformed"),
            FenError::BadSide => write!(f, "side to move must be w or b"),
            FenError::KingCount => write!(f, "each side needs exactly one king"),
            FenError::PawnOnBackRank => write!(f, "pawn on rank 1 or 8"),
            FenError::OpponentInCheck => write!(f, "side not to move is in check"),
            FenError::BadCastlingField => write!(f, "malformed castling field"),
            FenError::CastlingWithoutPieces => write!(f, "castling right without king and rook at home"),
            FenError::BadEnPassant => write!(f, "invalid en passant square"),
            FenError::BadCounter => write!(f, "invalid halfmove or fullmove counter"),
        }
    }
}

impl std::error::Error for FenError {}

#[derive(Clone, Debug, PartialEq, Eq)]
pub enum ReplayError {
    InvalidFen(FenError),
    /// The move at `index` (0-based) is not a legal UCI move in the position reached so far.
    /// Also returned when a move would overflow the halfmove or fullmove counter.
    IllegalMove { index: usize },
}

impl fmt::Display for ReplayError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            ReplayError::InvalidFen(e) => write!(f, "invalid fen: {e}"),
            ReplayError::IllegalMove { index } => write!(f, "illegal move at index {index}"),
        }
    }
}

impl std::error::Error for ReplayError {}

pub struct Replay {
    pub pos: Position,
    /// `repetition_key` of the start position and of the position after each move (len = moves + 1).
    pub keys: Vec<u64>,
    pub sans: Vec<String>,
}

// ---------------------------------------------------------------------------------------------
// Strict FEN

pub fn parse_fen_strict(fen: &str) -> Result<Position, FenError> {
    let fields: Vec<&str> = fen.split(' ').collect();
    if fields.len() != 6 || fields.iter().any(|f| f.is_empty()) {
        return Err(FenError::FieldCount);
    }
    let (placement, side, castling, ep, half, full) =
        (fields[0], fields[1], fields[2], fields[3], fields[4], fields[5]);

    // Piece placement: eight ranks, each summing to eight, known letters, digits 1-8 only.
    let ranks: Vec<&str> = placement.split('/').collect();
    if ranks.len() != 8 {
        return Err(FenError::RankCount);
    }
    let mut board = [' '; 64];
    for (i, row) in ranks.iter().enumerate() {
        let rank = 7 - i as u8; // 0-based, rank 8 first
        let mut file = 0u8;
        for ch in row.chars() {
            match ch {
                '1'..='8' => file += ch as u8 - b'0',
                'P' | 'N' | 'B' | 'R' | 'Q' | 'K' | 'p' | 'n' | 'b' | 'r' | 'q' | 'k' => {
                    if file >= 8 {
                        return Err(FenError::BadRank { rank: rank + 1 });
                    }
                    board[(rank * 8 + file) as usize] = ch;
                    file += 1;
                }
                _ => return Err(FenError::BadRank { rank: rank + 1 }),
            }
            if file > 8 {
                return Err(FenError::BadRank { rank: rank + 1 });
            }
        }
        if file != 8 {
            return Err(FenError::BadRank { rank: rank + 1 });
        }
    }

    let white_to_move = match side {
        "w" => true,
        "b" => false,
        _ => return Err(FenError::BadSide),
    };

    if board.iter().filter(|&&c| c == 'K').count() != 1 || board.iter().filter(|&&c| c == 'k').count() != 1 {
        return Err(FenError::KingCount);
    }
    if board[0..8].iter().chain(board[56..64].iter()).any(|&c| c == 'P' || c == 'p') {
        return Err(FenError::PawnOnBackRank);
    }

    // Castling: '-' or distinct letters from KQkq; each right needs king and rook at home.
    if castling != "-" {
        let mut seen = [false; 4];
        for ch in castling.chars() {
            let (idx, king_sq, rook_sq, king, rook) = match ch {
                'K' => (0, 4, 7, 'K', 'R'),
                'Q' => (1, 4, 0, 'K', 'R'),
                'k' => (2, 60, 63, 'k', 'r'),
                'q' => (3, 60, 56, 'k', 'r'),
                _ => return Err(FenError::BadCastlingField),
            };
            if seen[idx] {
                return Err(FenError::BadCastlingField);
            }
            seen[idx] = true;
            if board[king_sq] != king || board[rook_sq] != rook {
                return Err(FenError::CastlingWithoutPieces);
            }
        }
    }

    // En passant: on the rank behind an enemy pawn that has just made a double step.
    if ep != "-" {
        let b = ep.as_bytes();
        if b.len() != 2 || !(b'a'..=b'h').contains(&b[0]) {
            return Err(FenError::BadEnPassant);
        }
        let file = b[0] - b'a';
        let (want_rank, pawn, pawn_rank, origin_rank) =
            if white_to_move { (b'6', 'p', 4u8, 6u8) } else { (b'3', 'P', 3u8, 1u8) };
        if b[1] != want_rank {
            return Err(FenError::BadEnPassant);
        }
        let ep_rank = if white_to_move { 5u8 } else { 2u8 };
        if board[(pawn_rank * 8 + file) as usize] != pawn
            || board[(ep_rank * 8 + file) as usize] != ' '
            || board[(origin_rank * 8 + file) as usize] != ' '
        {
            return Err(FenError::BadEnPassant);
        }
    }

    if half.parse::<u16>().is_err() || full.parse::<u16>().map_or(true, |n| n == 0) {
        return Err(FenError::BadCounter);
    }

    // The text is now well formed, so `from_fen` cannot index out of bounds.
    let pos = Position::from_fen(fen).map_err(|_| FenError::FieldCount)?;
    let not_to_move = if pos.side == WHITE { BLACK } else { WHITE };
    if pos.in_check(Some(not_to_move)) {
        return Err(FenError::OpponentInCheck);
    }
    Ok(pos)
}

// ---------------------------------------------------------------------------------------------
// Status

/// Zobrist key for repetition detection (W-09): `pos.key` with the en passant file removed
/// unless an en passant capture is legal in `pos`.
pub fn repetition_key(pos: &Position) -> u64 {
    match pos.ep_sq {
        Some(ep) if !pos.legal_moves().iter().any(|m| m.is_ep) => {
            pos.key ^ Z_EPFILE[file_of(ep) as usize] ^ Z_EPFILE[8]
        }
        _ => pos.key,
    }
}

/// Result of the game in `pos`. `key_history` holds the `repetition_key` of earlier positions
/// of the game (as in `Replay::keys`); it may or may not end with `pos` itself.
/// Order: checkmate, stalemate, insufficient material, fifty-move, repetition.
pub fn status(pos: &Position, key_history: &[u64]) -> GameStatus {
    if pos.legal_moves().is_empty() {
        return if pos.in_check(None) { GameStatus::Checkmate } else { GameStatus::Stalemate };
    }
    if insufficient_material(pos) {
        return GameStatus::DrawInsufficientMaterial;
    }
    if pos.halfmove >= 100 {
        return GameStatus::DrawFiftyMove;
    }
    let key = repetition_key(pos);
    let mut count = key_history.iter().filter(|&&k| k == key).count();
    // Two consecutive positions never share a key (side to move differs), so if the last
    // entry is not `pos`, the history excludes it and it is counted here.
    if key_history.last() != Some(&key) {
        count += 1;
    }
    if count >= 3 {
        return GameStatus::DrawRepetition;
    }
    GameStatus::Ongoing
}

/// K v K, K+N v K, K+B v K, K+B v K+B with both bishops on the same square colour.
fn insufficient_material(pos: &Position) -> bool {
    let mut minors: Vec<(i8, u8)> = Vec::new();
    for (sq, &p) in pos.board.iter().enumerate() {
        if p < 0 || p == WK || p == BK {
            continue;
        }
        if p == WN || p == BN || p == WB || p == BB {
            minors.push((p, sq as u8));
        } else {
            return false; // pawn, rook or queen
        }
    }
    match minors.as_slice() {
        [] | [_] => true,
        [(a, sa), (b, sb)] => {
            let colour = |sq: u8| (file_of(sq) + rank_of(sq)) % 2;
            ((*a == WB && *b == BB) || (*a == BB && *b == WB)) && colour(*sa) == colour(*sb)
        }
        _ => false,
    }
}

// ---------------------------------------------------------------------------------------------
// SAN

fn square_name(sq: u8) -> String {
    format!("{}{}", (b'a' + file_of(sq)) as char, rank_of(sq) + 1)
}

/// Standard algebraic notation of `mv` in `pos`. `mv` must be legal in `pos`; an illegal move
/// is returned as its UCI string instead of panicking.
pub fn san(pos: &Position, mv: Move) -> String {
    let legal = pos.legal_moves();
    let Some(mv) = legal
        .iter()
        .copied()
        .find(|m| m.from_sq == mv.from_sq && m.to_sq == mv.to_sq && m.promo == mv.promo)
    else {
        return mv.uci();
    };

    let piece = pos.board[mv.from_sq as usize];
    let pt = type_of(piece);
    let is_capture = mv.is_ep || pos.board[mv.to_sq as usize] >= 0;

    let mut s = String::new();
    if mv.is_castle {
        s.push_str(if file_of(mv.to_sq) == 6 { "O-O" } else { "O-O-O" });
    } else if piece == WP || piece == BP {
        if is_capture {
            s.push((b'a' + file_of(mv.from_sq)) as char);
            s.push('x');
        }
        s.push_str(&square_name(mv.to_sq));
        if let Some(p) = mv.promo {
            s.push('=');
            s.push(piece_letter(p));
        }
    } else {
        s.push(piece_letter(pt));
        let rivals: Vec<&Move> = legal
            .iter()
            .filter(|m| {
                m.to_sq == mv.to_sq
                    && m.from_sq != mv.from_sq
                    && pos.board[m.from_sq as usize] == piece
            })
            .collect();
        if !rivals.is_empty() {
            let same_file = rivals.iter().any(|m| file_of(m.from_sq) == file_of(mv.from_sq));
            let same_rank = rivals.iter().any(|m| rank_of(m.from_sq) == rank_of(mv.from_sq));
            if !same_file {
                s.push((b'a' + file_of(mv.from_sq)) as char);
            } else if !same_rank {
                s.push((b'1' + rank_of(mv.from_sq)) as char);
            } else {
                s.push_str(&square_name(mv.from_sq));
            }
        }
        if is_capture {
            s.push('x');
        }
        s.push_str(&square_name(mv.to_sq));
    }

    let mut after = pos.clone();
    after.push(mv);
    if after.in_check(None) {
        s.push(if after.legal_moves().is_empty() { '#' } else { '+' });
    }
    s
}

fn piece_letter(pt: u8) -> char {
    match pt {
        1 => 'N',
        2 => 'B',
        3 => 'R',
        4 => 'Q',
        5 => 'K',
        _ => 'P',
    }
}

// ---------------------------------------------------------------------------------------------
// Perft and replay

/// Number of leaf nodes of the legal move tree to `depth`. `pos` is restored on return.
pub fn perft(pos: &mut Position, depth: u32) -> u64 {
    if depth == 0 {
        return 1;
    }
    let moves = pos.legal_moves();
    if depth == 1 {
        return moves.len() as u64;
    }
    let mut nodes = 0;
    for mv in moves {
        let u = pos.push(mv);
        nodes += perft(pos, depth - 1);
        pos.pop(u);
    }
    nodes
}

/// Plays `uci_moves` from `start_fen` (strict). Castling is the king's two-square move.
pub fn replay(start_fen: &str, uci_moves: &[&str]) -> Result<Replay, ReplayError> {
    let mut pos = parse_fen_strict(start_fen).map_err(ReplayError::InvalidFen)?;
    let mut keys = Vec::with_capacity(uci_moves.len() + 1);
    let mut sans = Vec::with_capacity(uci_moves.len());
    keys.push(repetition_key(&pos));
    for (index, uci) in uci_moves.iter().enumerate() {
        // Guard the u16 counters in `Position::push` against overflow.
        if pos.halfmove == u16::MAX || pos.fullmove == u16::MAX {
            return Err(ReplayError::IllegalMove { index });
        }
        let Some(mv) = pos.find_move_uci(uci) else {
            return Err(ReplayError::IllegalMove { index });
        };
        sans.push(san(&pos, mv));
        pos.push(mv);
        keys.push(repetition_key(&pos));
    }
    Ok(Replay { pos, keys, sans })
}

// ---------------------------------------------------------------------------------------------
// Smoke tests (full suites are T03)

#[cfg(test)]
mod tests {
    use super::*;
    use crate::engine::position::START_FEN;

    #[test]
    fn parse_fen_strict_accepts_start_and_rejects_bad() {
        // AC-32
        let p = parse_fen_strict(START_FEN).expect("start fen");
        assert_eq!(p.to_fen(), START_FEN);
        assert_eq!(parse_fen_strict("8/8/8/8/8/8/8/8 w - - 0 1").err(), Some(FenError::KingCount));
        assert_eq!(parse_fen_strict("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq -").err(), Some(FenError::FieldCount));
        assert_eq!(parse_fen_strict("rnbqkbnr/pppppppp/9/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1").err(), Some(FenError::BadRank { rank: 6 }));
        assert_eq!(parse_fen_strict("4k3/8/8/8/8/8/8/4K2R w Kk - 0 1").err(), Some(FenError::CastlingWithoutPieces));
        assert_eq!(parse_fen_strict("4k3/8/8/3pP3/8/8/8/4K3 w - e6 0 1").err(), Some(FenError::BadEnPassant));
        assert_eq!(parse_fen_strict("4k3/4Q3/8/8/8/8/8/4K3 w - - 0 1").err(), Some(FenError::OpponentInCheck));
        assert!(parse_fen_strict("4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1").is_ok());
    }

    #[test]
    fn status_checkmate_and_repetition() {
        // AC-05
        let r = replay(START_FEN, &["f2f3", "e7e5", "g2g4", "d8h4"]).unwrap();
        assert_eq!(status(&r.pos, &r.keys), GameStatus::Checkmate);
        let mut line = Vec::new();
        for _ in 0..2 {
            line.extend_from_slice(&["g1f3", "g8f6", "f3g1", "f6g8"]);
        }
        let r = replay(START_FEN, &line[..7]).unwrap();
        assert_eq!(status(&r.pos, &r.keys), GameStatus::Ongoing);
        let r = replay(START_FEN, &line).unwrap();
        assert_eq!(status(&r.pos, &r.keys), GameStatus::DrawRepetition);
        // Same result when the history leaves out the current position.
        assert_eq!(status(&r.pos, &r.keys[..r.keys.len() - 1]), GameStatus::DrawRepetition);
    }

    #[test]
    fn repetition_ignores_unusable_en_passant_w09() {
        // AC-05: after e2e4 no black pawn can capture en passant, so the position equals the
        // same placement reached later without the ep square.
        let r = replay(START_FEN, &["e2e4", "g8f6", "g1f3", "f6g8", "f3g1", "g8f6", "g1f3", "f6g8", "f3g1"]).unwrap();
        assert_eq!(r.keys[1], r.keys[5]);
        assert_eq!(r.keys[1], r.keys[9]);
        assert_eq!(status(&r.pos, &r.keys), GameStatus::DrawRepetition);
        // The search key still carries the ep file (search behaviour unchanged).
        let after_push = replay(START_FEN, &["e2e4"]).unwrap().pos.key;
        let later = replay(START_FEN, &["e2e4", "g8f6", "g1f3", "f6g8", "f3g1"]).unwrap().pos.key;
        assert_ne!(after_push, later);
    }

    #[test]
    fn status_insufficient_material_and_fifty() {
        // AC-05
        let p = parse_fen_strict("4k3/8/8/8/8/8/8/2B1KB2 w - - 0 1").unwrap();
        assert_eq!(status(&p, &[]), GameStatus::Ongoing); // two bishops is not in the list
        let p = parse_fen_strict("2b1k3/8/8/8/8/8/8/4KB2 w - - 0 1").unwrap();
        assert_eq!(status(&p, &[]), GameStatus::DrawInsufficientMaterial); // c8 and f1 both light
        let p = parse_fen_strict("4k3/8/8/8/8/8/8/R3K3 w - - 100 80").unwrap();
        assert_eq!(status(&p, &[]), GameStatus::DrawFiftyMove);
    }

    #[test]
    fn san_cases() {
        // AC-09
        let r = replay(START_FEN, &["e2e4", "d7d5", "e4d5", "g8f6", "f1b5", "c7c6"]).unwrap();
        assert_eq!(r.sans, ["e4", "d5", "exd5", "Nf6", "Bb5+", "c6"]);
        let r = replay("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1", &["e1g1", "e8c8"]).unwrap();
        assert_eq!(r.sans, ["O-O", "O-O-O"]);
        let r = replay("7k/3P4/8/8/8/8/8/4K3 w - - 0 1", &["d7d8q"]).unwrap();
        assert_eq!(r.sans, ["d8=Q+"]);
        let r = replay(START_FEN, &["f2f3", "e7e5", "g2g4", "d8h4"]).unwrap();
        assert_eq!(r.sans[3], "Qh4#");
        let p = parse_fen_strict("4k3/8/8/8/8/8/4K3/R6R w - - 0 1").unwrap();
        let mv = p.find_move_uci("a1d1").unwrap();
        assert_eq!(san(&p, mv), "Rad1");
    }

    #[test]
    fn perft_start_depth_3() {
        // AC-32
        let mut p = parse_fen_strict(START_FEN).unwrap();
        let key = p.key;
        assert_eq!(perft(&mut p, 3), 8_902);
        assert_eq!(p.key, key);
        assert_eq!(p.to_fen(), START_FEN);
    }

    #[test]
    fn replay_reports_illegal_index_and_never_panics() {
        // AC-32, W-13
        assert_eq!(replay(START_FEN, &["e2e4", "e2e4"]).err(), Some(ReplayError::IllegalMove { index: 1 }));
        assert!(matches!(replay("garbage", &[]), Err(ReplayError::InvalidFen(_))));
        let junk = ["", "é", "e9e10", "a1", "e7e8q", "\u{0}", "e2e4e5e6", "O-O"];
        for fen in ["", "/ / / / / / / w - - 0 1", "99999999/8/8/8/8/8/8/8 w - - 0 1", "k7/8/8/8/8/8/8/K7 w - é 0 1", "k7/8/8/8/8/8/8/K7 w - - 70000 1"] {
            let _ = replay(fen, &junk);
        }
        for m in junk {
            let _ = replay(START_FEN, &[m]);
        }
        assert_eq!(
            replay("k7/8/8/8/8/8/8/K7 w - - 65535 1", &["a1a2"]).err(),
            Some(ReplayError::IllegalMove { index: 0 })
        );
    }
}
