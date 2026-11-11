//! Bitboard utilities and precomputed attack tables (mirrors engine/bitboard.py).

use std::sync::OnceLock;

pub fn bb(sq: u8) -> u64 {
    1u64 << sq
}

pub fn file_of(sq: u8) -> u8 {
    sq & 7
}

pub fn rank_of(sq: u8) -> u8 {
    sq >> 3
}

pub fn pop_lsb(x: u64) -> (u8, u64) {
    let lsb = x & x.wrapping_neg();
    let idx = lsb.trailing_zeros() as u8;
    (idx, x ^ lsb)
}

pub fn iter_bits(mut x: u64) -> impl Iterator<Item = u8> {
    std::iter::from_fn(move || {
        if x == 0 {
            None
        } else {
            let (sq, rest) = pop_lsb(x);
            x = rest;
            Some(sq)
        }
    })
}

const KNIGHT_DELTAS: [(i8, i8); 8] = [
    (2, 1),
    (2, -1),
    (-2, 1),
    (-2, -1),
    (1, 2),
    (1, -2),
    (-1, 2),
    (-1, -2),
];

const KING_DELTAS: [(i8, i8); 8] = [
    (-1, -1),
    (-1, 0),
    (-1, 1),
    (0, -1),
    (0, 1),
    (1, -1),
    (1, 0),
    (1, 1),
];

pub const DIAG_DIRS: [i8; 4] = [9, 7, -7, -9];
pub const ORTHO_DIRS: [i8; 4] = [8, -8, 1, -1];

struct AttackTables {
    knight: [u64; 64],
    king: [u64; 64],
    pawn: [[u64; 64]; 2],
}

fn in_bounds(r: i8, c: i8) -> bool {
    (0..8).contains(&r) && (0..8).contains(&c)
}

fn init_tables() -> AttackTables {
    let mut knight = [0u64; 64];
    let mut king = [0u64; 64];
    let mut pawn = [[0u64; 64]; 2];

    for sq in 0u8..64 {
        let r = rank_of(sq) as i8;
        let c = file_of(sq) as i8;

        let mut k = 0u64;
        for (dr, dc) in KNIGHT_DELTAS {
            let rr = r + dr;
            let cc = c + dc;
            if in_bounds(rr, cc) {
                k |= bb((rr * 8 + cc) as u8);
            }
        }
        knight[sq as usize] = k;

        k = 0;
        for (dr, dc) in KING_DELTAS {
            let rr = r + dr;
            let cc = c + dc;
            if in_bounds(rr, cc) {
                k |= bb((rr * 8 + cc) as u8);
            }
        }
        king[sq as usize] = k;

        let mut w = 0u64;
        if r < 7 {
            if c > 0 {
                w |= bb(((r + 1) * 8 + (c - 1)) as u8);
            }
            if c < 7 {
                w |= bb(((r + 1) * 8 + (c + 1)) as u8);
            }
        }
        pawn[0][sq as usize] = w;

        let mut b = 0u64;
        if r > 0 {
            if c > 0 {
                b |= bb(((r - 1) * 8 + (c - 1)) as u8);
            }
            if c < 7 {
                b |= bb(((r - 1) * 8 + (c + 1)) as u8);
            }
        }
        pawn[1][sq as usize] = b;
    }

    AttackTables { knight, king, pawn }
}

static TABLES: OnceLock<AttackTables> = OnceLock::new();

fn tables() -> &'static AttackTables {
    TABLES.get_or_init(init_tables)
}

pub fn knight_attacks(sq: u8) -> u64 {
    if sq >= 64 {
        return 0;
    }
    tables().knight[sq as usize]
}

pub fn king_attacks(sq: u8) -> u64 {
    if sq >= 64 {
        return 0;
    }
    tables().king[sq as usize]
}

pub fn pawn_attacks(side: u8, sq: u8) -> u64 {
    if sq >= 64 {
        return 0;
    }
    tables().pawn[side as usize][sq as usize]
}

pub fn sliding_attacks(sq: u8, occ: u64, deltas: &[i8]) -> u64 {
    let delta_to_step = |d: i8| -> (i8, i8) {
        match d {
            9 => (1, 1),
            7 => (1, -1),
            -7 => (-1, 1),
            -9 => (-1, -1),
            8 => (1, 0),
            -8 => (-1, 0),
            1 => (0, 1),
            -1 => (0, -1),
            _ => (0, 0),
        }
    };

    let mut attacks = 0u64;
    let r0 = rank_of(sq) as i8;
    let c0 = file_of(sq) as i8;

    for &d in deltas {
        let (dr, dc) = delta_to_step(d);
        let mut r = r0 + dr;
        let mut c = c0 + dc;
        while in_bounds(r, c) {
            let s2 = (r * 8 + c) as u8;
            attacks |= bb(s2);
            if occ & bb(s2) != 0 {
                break;
            }
            r += dr;
            c += dc;
        }
    }
    attacks
}
