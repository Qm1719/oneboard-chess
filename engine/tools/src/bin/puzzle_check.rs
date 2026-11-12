//! `puzzle-check`: replays Lichess puzzle lines on the engine (architecture.md §7.3, AC-34).
//!
//! Usage:
//!   puzzle-check <puzzles.csv> [--report <out.csv>]   candidate mode: every row gets a verdict
//!   puzzle-check --strict <puzzles.csv>                shipped-file mode: stop at the first bad row
//!
//! Per row: strict FEN; the move count is even and at least 2; each move is legal in order; a row
//! with a `mateInN` theme ends in checkmate after exactly N user moves.
//! A castling move written as king-takes-rook (`e1h1`, `e1a1`, `e8h8`, `e8a8`) is rewritten to the
//! king's two-square move when the written move is illegal and the rewritten one is a legal
//! castling move (the only reading). Candidate mode reports such rows as `rewritten`; strict mode
//! treats them as invalid, because the shipped file must already be in standard UCI (api.md §2.2).
//!
//! Columns are read by header name. No field contains a comma or a quote in this data set, so a
//! plain split is used; a row with the wrong number of fields is invalid.

use std::collections::BTreeMap;
use std::fs::File;
use std::io::{BufRead, BufReader, BufWriter, Write};
use std::process::ExitCode;

use oppochess::rules::{self, GameStatus};
use oppochess::Position;

#[derive(Debug, PartialEq, Eq)]
enum Verdict {
    Ok,
    /// The line with king-takes-rook castling rewritten; the count of rewritten moves.
    Rewritten(Vec<String>, usize),
    Invalid(String),
}

fn castling_rewrite(uci: &str) -> Option<&'static str> {
    match uci {
        "e1h1" => Some("e1g1"),
        "e1a1" => Some("e1c1"),
        "e8h8" => Some("e8g8"),
        "e8a8" => Some("e8c8"),
        _ => None,
    }
}

/// N from a `mateInN` theme, if any.
fn mate_in(themes: &str) -> Option<usize> {
    themes
        .split_whitespace()
        .find_map(|t| t.strip_prefix("mateIn"))
        .and_then(|n| n.parse().ok())
}

fn check_row(fen: &str, moves: &str, themes: &str) -> Verdict {
    let written: Vec<&str> = moves.split_whitespace().collect();
    if written.len() < 2 || written.len() % 2 != 0 {
        return Verdict::Invalid(format!("move count {} is not even and at least 2", written.len()));
    }
    let mut pos: Position = match rules::parse_fen_strict(fen) {
        Ok(p) => p,
        Err(e) => return Verdict::Invalid(format!("fen: {e}")),
    };

    // Pass 1: normalise castling, move by move, on the position reached so far.
    let mut line: Vec<String> = Vec::with_capacity(written.len());
    let mut rewritten = 0;
    for (i, uci) in written.iter().enumerate() {
        let mv = match pos.find_move_uci(uci) {
            Some(mv) => mv,
            None => match castling_rewrite(uci).and_then(|alt| pos.find_move_uci(alt)) {
                Some(mv) if mv.is_castle => {
                    rewritten += 1;
                    mv
                }
                _ => return Verdict::Invalid(format!("illegal move {uci} at index {i}")),
            },
        };
        line.push(mv.uci());
        pos.push(mv);
    }

    // Pass 2: authoritative replay of the normalised line, then the mate rule.
    let refs: Vec<&str> = line.iter().map(String::as_str).collect();
    let r = match rules::replay(fen, &refs) {
        Ok(r) => r,
        Err(e) => return Verdict::Invalid(format!("replay: {e}")),
    };
    if let Some(n) = mate_in(themes) {
        if refs.len() / 2 != n {
            return Verdict::Invalid(format!("mateIn{n} but {} user moves", refs.len() / 2));
        }
        if rules::status(&r.pos, &r.keys) != GameStatus::Checkmate {
            return Verdict::Invalid(format!("mateIn{n} does not end in checkmate"));
        }
    }
    if rewritten > 0 {
        Verdict::Rewritten(line, rewritten)
    } else {
        Verdict::Ok
    }
}

fn reason_kind(reason: &str) -> String {
    // Group "illegal move e1h1 at index 3" as "illegal move" for the summary.
    if reason.starts_with("illegal move") {
        "illegal move".into()
    } else {
        reason.split(':').next().unwrap_or(reason).into()
    }
}

fn run(args: &[String]) -> Result<bool, String> {
    let mut strict = false;
    let mut input: Option<&str> = None;
    let mut report: Option<&str> = None;
    let mut it = args.iter();
    while let Some(a) = it.next() {
        match a.as_str() {
            "--strict" => strict = true,
            "--report" => report = Some(it.next().ok_or("--report needs a path")?),
            _ if input.is_none() => input = Some(a),
            _ => return Err(format!("unexpected argument {a}")),
        }
    }
    let input = input.ok_or("usage: puzzle-check [--strict] <puzzles.csv> [--report <out.csv>]")?;
    let reader = BufReader::new(File::open(input).map_err(|e| format!("{input}: {e}"))?);
    let mut lines = reader.lines();
    let header = lines.next().ok_or("empty file")?.map_err(|e| e.to_string())?;
    let cols: Vec<&str> = header.split(',').collect();
    let col = |name: &str| cols.iter().position(|c| *c == name).ok_or(format!("missing column {name}"));
    let (c_id, c_fen, c_moves, c_themes) = (col("PuzzleId")?, col("FEN")?, col("Moves")?, col("Themes")?);

    let mut out = match report {
        Some(p) => {
            let mut w = BufWriter::new(File::create(p).map_err(|e| format!("{p}: {e}"))?);
            writeln!(w, "PuzzleId,Status,Moves,Reason").map_err(|e| e.to_string())?;
            Some(w)
        }
        None => None,
    };

    let (mut checked, mut ok, mut rewritten_rows, mut rewritten_moves, mut invalid) = (0u64, 0u64, 0u64, 0u64, 0u64);
    let mut reasons: BTreeMap<String, u64> = BTreeMap::new();
    for (n, line) in lines.enumerate() {
        let line = line.map_err(|e| e.to_string())?;
        if line.is_empty() {
            continue;
        }
        checked += 1;
        let f: Vec<&str> = line.split(',').collect();
        let (id, verdict) = if f.len() != cols.len() {
            (f.first().copied().unwrap_or(""), Verdict::Invalid(format!("{} fields, expected {}", f.len(), cols.len())))
        } else {
            (f[c_id], check_row(f[c_fen], f[c_moves], f[c_themes]))
        };
        let verdict = match verdict {
            Verdict::Rewritten(_, _) if strict => Verdict::Invalid("king-takes-rook castling in shipped file".into()),
            v => v,
        };
        let (status, moves, reason) = match &verdict {
            Verdict::Ok => {
                ok += 1;
                ("ok", f.get(c_moves).copied().unwrap_or("").to_string(), String::new())
            }
            Verdict::Rewritten(l, k) => {
                rewritten_rows += 1;
                rewritten_moves += *k as u64;
                ("rewritten", l.join(" "), String::new())
            }
            Verdict::Invalid(r) => {
                invalid += 1;
                *reasons.entry(reason_kind(r)).or_default() += 1;
                ("invalid", String::new(), r.clone())
            }
        };
        if strict && invalid > 0 {
            eprintln!(
                "INVALID row {} id={} fen={} moves={} : {}",
                n + 2,
                id,
                f.get(c_fen).copied().unwrap_or(""),
                f.get(c_moves).copied().unwrap_or(""),
                reason
            );
            break;
        }
        if let Some(w) = out.as_mut() {
            writeln!(w, "{id},{status},{moves},{reason}").map_err(|e| e.to_string())?;
        }
    }
    if let Some(mut w) = out {
        w.flush().map_err(|e| e.to_string())?;
    }

    println!("puzzle-check {input}");
    println!("checked {checked}");
    println!("ok {ok}");
    println!("castling rewritten rows {rewritten_rows} (moves {rewritten_moves})");
    println!("invalid {invalid}");
    for (r, c) in &reasons {
        println!("  {r}: {c}");
    }
    Ok(invalid == 0)
}

fn main() -> ExitCode {
    let args: Vec<String> = std::env::args().skip(1).collect();
    let strict = args.iter().any(|a| a == "--strict");
    match run(&args) {
        Ok(true) => ExitCode::SUCCESS,
        // Candidate mode expects some invalid rows; only strict mode fails on them.
        Ok(false) if !strict => ExitCode::SUCCESS,
        Ok(false) => ExitCode::FAILURE,
        Err(e) => {
            eprintln!("puzzle-check: {e}");
            ExitCode::from(2)
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    // AC-34: the example from architecture.md §7.1.
    #[test]
    fn spec_example_is_ok() {
        let v = check_row(
            "q3k1nr/1pp1nQpp/3p4/1P2p3/4P3/B1PP1b2/B5PP/5K2 b k - 0 17",
            "e8d7 a2e6 d7d8 f7f8",
            "mate mateIn2 middlegame short",
        );
        assert_eq!(v, Verdict::Ok);
    }

    // AC-34: king-takes-rook is rewritten only when it is the castling reading.
    #[test]
    fn king_takes_rook_is_rewritten() {
        let fen = "r3k2r/pppq1ppp/8/8/8/8/PPPQ1PPP/R3K2R w KQkq - 0 1";
        match check_row(fen, "e1h1 e8a8", "") {
            Verdict::Rewritten(l, 2) => assert_eq!(l, ["e1g1", "e8c8"]),
            v => panic!("{v:?}"),
        }
        assert_eq!(check_row(fen, "e1g1 e8c8", ""), Verdict::Ok);
    }

    // AC-34: a rook on e1 going to g1 is not castling; e1h1 must not be "fixed" into it.
    #[test]
    fn rook_move_is_not_rewritten() {
        // e1h1 is blocked by the own knight, e1g1 is a legal rook move but not castling.
        let fen = "4k3/8/8/8/8/8/8/K3R2N w - - 0 1";
        assert!(matches!(check_row(fen, "e1h1 e8d8", ""), Verdict::Invalid(_)));
    }

    // AC-34
    #[test]
    fn odd_count_bad_fen_and_false_mate_are_invalid() {
        let start = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";
        assert!(matches!(check_row(start, "e2e4", ""), Verdict::Invalid(_)));
        assert!(matches!(check_row("8/8/8/8/8/8/8/8 w - - 0 1", "e2e4 e7e5", ""), Verdict::Invalid(_)));
        assert!(matches!(check_row(start, "e2e4 e7e5", "mateIn1"), Verdict::Invalid(_)));
        assert_eq!(check_row(start, "e2e4 e7e5", "opening"), Verdict::Ok);
    }
}
