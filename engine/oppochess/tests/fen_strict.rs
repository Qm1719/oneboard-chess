//! `test-strategy.md` §2.4: every rejection rule of `api.md` §1 has a failing FEN; valid FENs
//! parse and print back identically.

use oppochess::rules::{parse_fen_strict, FenError};

#[test]
fn rejects_each_rule() {
    // AC-32
    let cases: &[(&str, FenError, &str)] = &[
        ("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0", FenError::FieldCount, "five fields"),
        ("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1 x", FenError::FieldCount, "seven fields"),
        ("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR  w KQkq - 0 1", FenError::FieldCount, "double space"),
        ("", FenError::FieldCount, "empty"),
        ("rnbqkbnr/pppppppp/7/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", FenError::BadRank { rank: 6 }, "rank sums to 7"),
        ("rnbqkbnr/ppppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", FenError::BadRank { rank: 7 }, "rank sums to 9"),
        ("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBN w KQkq - 0 1", FenError::BadRank { rank: 1 }, "rank sums to 7 (last)"),
        ("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNX w KQkq - 0 1", FenError::BadRank { rank: 1 }, "unknown letter"),
        ("rnbqkbnr/pppppppp/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", FenError::RankCount, "seven ranks"),
        ("rnbqkbnr/pppppppp/8/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", FenError::RankCount, "nine ranks"),
        ("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR x KQkq - 0 1", FenError::BadSide, "side x"),
        ("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR W KQkq - 0 1", FenError::BadSide, "side W"),
        ("4k3/8/8/8/8/8/8/8 w - - 0 1", FenError::KingCount, "no white king"),
        ("4k3/8/8/8/8/8/8/2K1K3 w - - 0 1", FenError::KingCount, "two white kings"),
        ("3kk3/8/8/8/8/8/8/4K3 w - - 0 1", FenError::KingCount, "two black kings"),
        ("P3k3/8/8/8/8/8/8/4K3 w - - 0 1", FenError::PawnOnBackRank, "white pawn on rank 8"),
        ("4k3/8/8/8/8/8/8/p3K3 w - - 0 1", FenError::PawnOnBackRank, "black pawn on rank 1"),
        ("4k3/4Q3/8/8/8/8/8/4K3 w - - 0 1", FenError::OpponentInCheck, "black in check, white to move"),
        ("4k3/8/8/8/8/8/4q3/4K3 b - - 0 1", FenError::OpponentInCheck, "white in check, black to move"),
        ("4k3/8/8/8/8/8/8/4K2R w Q - 0 1", FenError::CastlingWithoutPieces, "Q without rook a1"),
        ("4k3/8/8/8/8/8/8/R4K1R w K - 0 1", FenError::CastlingWithoutPieces, "K with king off e1"),
        ("r3k3/8/8/8/8/8/8/4K3 w k - 0 1", FenError::CastlingWithoutPieces, "k without rook h8"),
        ("4k2r/8/8/8/8/8/8/4K3 w q - 0 1", FenError::CastlingWithoutPieces, "q without rook a8"),
        ("4k3/8/8/8/8/8/8/R3K2R w KK - 0 1", FenError::BadCastlingField, "repeated letter"),
        ("4k3/8/8/8/8/8/8/R3K2R w X - 0 1", FenError::BadCastlingField, "unknown letter"),
        ("4k3/8/8/3pP3/8/8/8/4K3 w - d5 0 1", FenError::BadEnPassant, "ep on rank 5"),
        ("4k3/8/8/3pP3/8/8/8/4K3 w - d3 0 1", FenError::BadEnPassant, "ep on rank 3 with white to move"),
        ("4k3/8/8/3pP3/8/8/8/4K3 w - e6 0 1", FenError::BadEnPassant, "no black pawn in front of e6"),
        ("4k3/8/8/8/3Pp3/8/8/4K3 b - e3 0 1", FenError::BadEnPassant, "no white pawn in front of e3"),
        ("4k3/8/8/8/3Pp3/8/8/4K3 b - d6 0 1", FenError::BadEnPassant, "ep on rank 6 with black to move"),
        ("4k3/3p4/8/3pP3/8/8/8/4K3 w - d6 0 1", FenError::BadEnPassant, "origin square d7 occupied"),
        ("4k3/8/8/3pP3/8/8/8/4K3 w - i6 0 1", FenError::BadEnPassant, "file i"),
        ("4k3/8/8/8/8/8/8/4K3 w - - x 1", FenError::BadCounter, "halfmove not a number"),
        ("4k3/8/8/8/8/8/8/4K3 w - - 0 0", FenError::BadCounter, "fullmove 0"),
    ];
    for (fen, expected, name) in cases {
        assert_eq!(parse_fen_strict(fen).err().as_ref(), Some(expected), "{name}: {fen}");
    }
}

#[test]
fn accepts_and_round_trips_valid_fens() {
    // AC-32
    let valid = [
        "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
        "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1",
        "rnbqkbnr/ppp1p1pp/8/3pPp2/8/8/PPPP1PPP/RNBQKBNR w KQkq f6 0 3",
        "rnbqkbnr/pppp1ppp/8/8/3Pp3/8/PPP1PPPP/RNBQKBNR b KQkq d3 0 2",
        "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1",
        "r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1",
        "rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8",
        "r3k2r/8/8/8/8/8/8/R3K2R b Kq - 5 30",
        "r3k3/1p3p2/8/8/8/8/1P3P2/R3K3 b Qq - 0 1",
        "8/8/8/K2pP2r/8/8/8/7k w - d6 0 1",
        "4k3/8/8/8/8/8/4q3/4K3 w - - 99 120",
    ];
    for fen in valid {
        let p = parse_fen_strict(fen).unwrap_or_else(|e| panic!("{fen}: {e}"));
        assert_eq!(p.to_fen(), fen);
    }
}
