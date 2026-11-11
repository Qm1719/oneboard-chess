//! Level availability when NNUE assets are missing (mirrors engine/level_policy.py).

use crate::engine::sf_nnue_bridge;

pub const LEVELS_REQUIRING_NNUE: &[u8] = &[3, 4, 7, 8, 9, 10];
pub const LEVELS_WITHOUT_NNUE: &[u8] = &[1, 2, 5, 6];

pub fn nnue_available() -> bool {
    sf_nnue_bridge::nnue_available()
}

pub fn allowed_levels(nnue_ok: Option<bool>) -> Vec<u8> {
    let ok = nnue_ok.unwrap_or_else(nnue_available);
    if ok {
        (1..=10).collect()
    } else {
        LEVELS_WITHOUT_NNUE.to_vec()
    }
}

pub fn is_level_allowed(level: u8, nnue_ok: Option<bool>) -> bool {
    let lv = level.clamp(1, 10);
    allowed_levels(nnue_ok).contains(&lv)
}

pub fn clamp_level(level: u8, nnue_ok: Option<bool>) -> u8 {
    let lv = level.clamp(1, 10);
    let allow = allowed_levels(nnue_ok);
    if allow.contains(&lv) {
        return lv;
    }
    allow.iter().rev().find(|&&a| a <= lv).copied().unwrap_or(allow[0])
}

pub fn max_allowed_level(nnue_ok: Option<bool>) -> u8 {
    *allowed_levels(nnue_ok).last().unwrap_or(&10)
}
