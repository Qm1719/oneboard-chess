//! Re-validates the committed puzzle asset with `puzzle-check --strict` (AC-34, test-strategy.md §3).
//! Strict mode stops at the first invalid row and names it (id, FEN, moves, reason); a
//! king-takes-rook castling form counts as invalid in the shipped file.

use std::path::PathBuf;
use std::process::Command;

fn assets() -> PathBuf {
    PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("../../app/src/main/assets/puzzles")
}

/// The integer after `"count":` in manifest.json (no JSON crate in this workspace).
fn manifest_count(manifest: &str) -> u64 {
    let rest = manifest.split("\"count\":").nth(1).expect("manifest has count");
    rest.trim_start()
        .chars()
        .take_while(char::is_ascii_digit)
        .collect::<String>()
        .parse()
        .expect("count is a number")
}

// AC-34
#[test]
fn shipped_puzzles_replay_legally_with_zero_invalid() {
    let csv = assets().join("puzzles_v1.csv");
    let out = Command::new(env!("CARGO_BIN_EXE_puzzle-check"))
        .arg("--strict")
        .arg(&csv)
        .output()
        .expect("run puzzle-check");
    let stdout = String::from_utf8_lossy(&out.stdout);
    let stderr = String::from_utf8_lossy(&out.stderr);
    assert!(out.status.success(), "puzzle-check failed:\n{stderr}\n{stdout}");
    assert!(stdout.lines().any(|l| l == "invalid 0"), "{stdout}");
}

// AC-34: the manifest count equals the number of rows, and the file stays within the size budget.
#[test]
fn manifest_count_matches_rows_and_file_is_small() {
    let csv = std::fs::read_to_string(assets().join("puzzles_v1.csv")).expect("read csv");
    let manifest = std::fs::read_to_string(assets().join("manifest.json")).expect("read manifest");
    let rows = csv.lines().skip(1).filter(|l| !l.is_empty()).count() as u64;
    assert_eq!(manifest_count(&manifest), rows);
    assert!(csv.len() <= 1_500_000, "puzzles_v1.csv is {} bytes", csv.len());
}
