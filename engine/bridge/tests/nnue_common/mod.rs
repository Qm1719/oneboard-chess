//! Shared helpers for the NNUE tests (`--features nnue`).
//!
//! The networks are taken from the app's assets (`app/src/main/assets/nnue`): the small one is
//! stored as is, the big one gzipped (it is over GitHub's 100 MB file limit). They are unpacked
//! once with the system `gzip` into Cargo's per-target temporary directory.

#![allow(dead_code)]

use std::fs;
use std::path::{Path, PathBuf};
use std::process::Command;
use std::sync::OnceLock;

pub const BIG: &str = "nn-c288c895ea92.nnue";
pub const SMALL: &str = "nn-37f18f62d772.nnue";
pub const BIG_BYTES: u64 = 108_919_594;

fn assets() -> PathBuf {
    Path::new(env!("CARGO_MANIFEST_DIR")).join("../../app/src/main/assets/nnue")
}

/// Directory holding both networks, unpacked.
pub fn nets_dir() -> &'static Path {
    static DIR: OnceLock<PathBuf> = OnceLock::new();
    DIR.get_or_init(|| {
        let dir = Path::new(env!("CARGO_TARGET_TMPDIR")).join("nnue");
        fs::create_dir_all(&dir).unwrap();
        let big = dir.join(BIG);
        if fs::metadata(&big).map(|m| m.len()).ok() != Some(BIG_BYTES) {
            let tmp = dir.join(format!("{BIG}.part"));
            let out = fs::File::create(&tmp).unwrap();
            let status = Command::new("gzip")
                .arg("-dc")
                .arg(assets().join(format!("{BIG}.gz")))
                .stdout(out)
                .status()
                .expect("gzip must be installed to unpack the big network");
            assert!(status.success(), "gzip failed: {status}");
            fs::rename(&tmp, &big).unwrap();
        }
        fs::copy(assets().join(SMALL), dir.join(SMALL)).unwrap();
        dir
    })
}

pub fn big_path() -> String {
    nets_dir().join(BIG).to_string_lossy().into_owned()
}

/// Small deterministic generator, so the tests need no extra crate.
pub struct Lcg(pub u64);

impl Lcg {
    pub fn next(&mut self) -> u64 {
        self.0 = self.0.wrapping_mul(6364136223846793005).wrapping_add(1442695040888963407);
        self.0 >> 33
    }
    pub fn below(&mut self, n: usize) -> usize {
        (self.next() % n as u64) as usize
    }
}

/// Resident memory of this process in kB (Linux).
pub fn rss_kb() -> u64 {
    fs::read_to_string("/proc/self/status")
        .ok()
        .and_then(|s| {
            s.lines()
                .find(|l| l.starts_with("VmRSS:"))
                .and_then(|l| l.split_whitespace().nth(1))
                .and_then(|v| v.parse().ok())
        })
        .unwrap_or(0)
}
