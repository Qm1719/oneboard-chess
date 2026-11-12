//! `test-strategy.md` §2.9: a missing or damaged network returns an error and does not crash;
//! levels 7–8 answer `nnue_missing` until a load succeeds, level 6 always works (T26, AC-37).
//! One test, in its own process, because the loaded network is global and the order matters.

#![cfg(feature = "nnue")]

mod nnue_common;

use std::fs;

use nnue_common::{big_path, nets_dir, BIG, SMALL};
use oneboard_engine::{best_move_str, init_nnue_str, version_str};

const START: &str = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";

fn code(resp: &str) -> Option<&str> {
    resp.lines().find_map(|l| l.strip_prefix("code="))
}

#[test]
fn bad_files_fail_cleanly_then_a_good_load_works() {
    assert_eq!(code(&best_move_str(START, "e2e4", 7, 1)), Some("nnue_missing"));
    assert_eq!(code(&best_move_str(START, "e2e4", 8, 2)), Some("nnue_missing"));
    assert!(best_move_str(START, "e2e4", 6, 3).starts_with("ok\n"));

    // Missing file.
    let resp = init_nnue_str("/nonexistent/nn-c288c895ea92.nnue");
    assert_eq!(code(&resp), Some("nnue_load"), "{resp}");

    // Truncated big network beside a good small one.
    let bad = std::env::temp_dir().join(format!("oneboard-nnue-truncated-{}", std::process::id()));
    fs::create_dir_all(&bad).unwrap();
    let full = fs::read(nets_dir().join(BIG)).unwrap();
    fs::write(bad.join(BIG), &full[..1 << 20]).unwrap();
    drop(full);
    fs::copy(nets_dir().join(SMALL), bad.join(SMALL)).unwrap();
    let resp = init_nnue_str(&bad.join(BIG).to_string_lossy());
    assert_eq!(code(&resp), Some("nnue_load"), "{resp}");

    // Good big network, small one missing from the directory.
    fs::remove_file(bad.join(BIG)).unwrap();
    fs::remove_file(bad.join(SMALL)).unwrap();
    fs::hard_link(nets_dir().join(BIG), bad.join(BIG))
        .or_else(|_| fs::copy(nets_dir().join(BIG), bad.join(BIG)).map(|_| ()))
        .unwrap();
    let resp = init_nnue_str(&bad.join(BIG).to_string_lossy());
    assert_eq!(code(&resp), Some("nnue_load"), "{resp}");
    let _ = fs::remove_dir_all(&bad);

    // Still no silent fallback after the failures.
    assert_eq!(code(&best_move_str(START, "e2e4", 7, 4)), Some("nnue_missing"));
    assert!(version_str().ends_with("nnue_built=1 nnue_loaded=0"), "{}", version_str());

    // A good load afterwards works.
    assert_eq!(init_nnue_str(&big_path()), "ok");
    assert!(best_move_str(START, "e2e4", 7, 5).starts_with("ok\n"));
}
