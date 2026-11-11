//! PST + basic opening terms (mirrors engine/evaluation.py).

use crate::engine::bitboard::{file_of, rank_of};
use crate::engine::position::{color_of, type_of, Position, BLACK, WHITE};

pub const PIECE_VALUE: [i32; 6] = [100, 320, 330, 500, 900, 0];

const PAWN_MID_PST: [[i32; 8]; 8] = [
    [0, 0, 0, 0, 0, 0, 0, 0],
    [50, 50, 50, 50, 50, 50, 50, 50],
    [10, 10, 20, 30, 30, 20, 10, 10],
    [5, 5, 10, 25, 25, 10, 5, 5],
    [0, 0, 0, 20, 20, 0, 0, 0],
    [5, -5, -10, 0, 0, -10, -5, 5],
    [5, 10, 10, -20, -20, 10, 10, 5],
    [0, 0, 0, 0, 0, 0, 0, 0],
];

const PAWN_END_PST: [[i32; 8]; 8] = [
    [0, 0, 0, 0, 0, 0, 0, 0],
    [80, 80, 80, 80, 80, 80, 80, 80],
    [50, 50, 50, 50, 50, 50, 50, 50],
    [30, 30, 30, 30, 30, 30, 30, 30],
    [20, 20, 20, 20, 20, 20, 20, 20],
    [10, 10, 10, 10, 10, 10, 10, 10],
    [10, 10, 10, 10, 10, 10, 10, 10],
    [0, 0, 0, 0, 0, 0, 0, 0],
];

const KNIGHT_PST: [[i32; 8]; 8] = [
    [-50, -40, -30, -30, -30, -30, -40, -50],
    [-40, -20, 0, 0, 0, 0, -20, -40],
    [-30, 0, 10, 15, 15, 10, 0, -30],
    [-30, 5, 15, 20, 20, 15, 5, -30],
    [-30, 0, 15, 20, 20, 15, 0, -30],
    [-30, 5, 10, 15, 15, 10, 5, -30],
    [-40, -20, 0, 5, 5, 0, -20, -40],
    [-50, -40, -30, -30, -30, -30, -40, -50],
];

const BISHOP_PST: [[i32; 8]; 8] = [
    [-20, -10, -10, -10, -10, -10, -10, -20],
    [-10, 0, 0, 0, 0, 0, 0, -10],
    [-10, 0, 5, 10, 10, 5, 0, -10],
    [-10, 5, 5, 10, 10, 5, 5, -10],
    [-10, 0, 10, 10, 10, 10, 0, -10],
    [-10, 10, 10, 10, 10, 10, 10, -10],
    [-10, 5, 0, 0, 0, 0, 5, -10],
    [-20, -10, -10, -10, -10, -10, -10, -20],
];

const ROOK_PST: [[i32; 8]; 8] = [
    [0, 0, 0, 0, 0, 0, 0, 0],
    [5, 10, 10, 10, 10, 10, 10, 5],
    [-5, 0, 0, 0, 0, 0, 0, -5],
    [-5, 0, 0, 0, 0, 0, 0, -5],
    [-5, 0, 0, 0, 0, 0, 0, -5],
    [-5, 0, 0, 0, 0, 0, 0, -5],
    [-5, 0, 0, 0, 0, 0, 0, -5],
    [0, 0, 0, 5, 5, 0, 0, 0],
];

const QUEEN_PST: [[i32; 8]; 8] = [
    [-20, -10, -10, -5, -5, -10, -10, -20],
    [-10, 0, 0, 0, 0, 0, 0, -10],
    [-10, 0, 5, 5, 5, 5, 0, -10],
    [-5, 0, 5, 5, 5, 5, 0, -5],
    [0, 0, 5, 5, 5, 5, 0, -5],
    [-10, 5, 5, 5, 5, 5, 0, -10],
    [-10, 0, 5, 0, 0, 0, 0, -10],
    [-20, -10, -10, -5, -5, -10, -10, -20],
];

const KING_MID_PST: [[i32; 8]; 8] = [
    [-30, -40, -40, -50, -50, -40, -40, -30],
    [-30, -40, -40, -50, -50, -40, -40, -30],
    [-30, -40, -40, -50, -50, -40, -40, -30],
    [-30, -40, -40, -50, -50, -40, -40, -30],
    [-20, -30, -30, -40, -40, -30, -30, -20],
    [-10, -20, -20, -20, -20, -20, -20, -10],
    [20, 20, 0, 0, 0, 0, 20, 20],
    [20, 30, 10, 0, 0, 10, 30, 20],
];

const KING_END_PST: [[i32; 8]; 8] = [
    [-50, -40, -30, -20, -20, -30, -40, -50],
    [-30, -20, -10, 0, 0, -10, -20, -30],
    [-30, -10, 20, 30, 30, 20, -10, -30],
    [-30, -10, 30, 40, 40, 30, -10, -30],
    [-30, -10, 30, 40, 40, 30, -10, -30],
    [-30, -10, 20, 30, 30, 20, -10, -30],
    [-30, -30, 0, 0, 0, 0, -30, -30],
    [-50, -30, -30, -30, -30, -30, -30, -50],
];

fn endgame_t(pos: &Position) -> f64 {
    let mut w = 0i32;
    let mut b = 0i32;
    for &p in &pos.board {
        if p < 0 {
            continue;
        }
        let pt = type_of(p);
        if pt == 5 || pt == 0 {
            continue;
        }
        let val = PIECE_VALUE[pt as usize];
        if color_of(p) == WHITE {
            w += val;
        } else {
            b += val;
        }
    }
    let max_side = w.max(b);
    1.0 - (max_side as f64 / 3200.0).min(1.0)
}

fn pst_value(pt: u8, sq: u8, color: u8, et: f64) -> i32 {
    let r = rank_of(sq);
    let c = file_of(sq) as usize;
    let idx = if color == WHITE { 7 - r } else { r } as usize;
    match pt {
        0 => {
            let mid = PAWN_MID_PST[idx][c];
            let end = PAWN_END_PST[idx][c];
            ((1.0 - et) * mid as f64 + et * end as f64) as i32
        }
        5 => {
            let mid = KING_MID_PST[idx][c];
            let end = KING_END_PST[idx][c];
            ((1.0 - et) * mid as f64 + et * end as f64) as i32
        }
        1 => KNIGHT_PST[idx][c],
        2 => BISHOP_PST[idx][c],
        3 => ROOK_PST[idx][c],
        4 => QUEEN_PST[idx][c],
        _ => 0,
    }
}

fn pawn_structure_score(pos: &Position) -> i32 {
    let mut white_pawns = Vec::new();
    let mut black_pawns = Vec::new();
    for (sq, &p) in pos.board.iter().enumerate() {
        if p < 0 {
            continue;
        }
        if type_of(p) == 0 {
            let r = rank_of(sq as u8);
            let f = file_of(sq as u8);
            if color_of(p) == WHITE {
                white_pawns.push((r, f));
            } else {
                black_pawns.push((r, f));
            }
        }
    }

    let mut score = 0;
    let passed_bonus = [0, 10, 15, 25, 40, 60, 90, 0];

    for (r, f) in &white_pawns {
        if !black_pawns
            .iter()
            .any(|(br, bf)| (*bf as i8 - *f as i8).abs() <= 1 && *br > *r)
        {
            score += passed_bonus[*r as usize];
        }
    }
    for (r, f) in &black_pawns {
        if !white_pawns
            .iter()
            .any(|(wr, wf)| (*wf as i8 - *f as i8).abs() <= 1 && *wr < *r)
        {
            score -= passed_bonus[(7 - *r) as usize];
        }
    }
    score
}

fn file_pawns(pos: &Position, file_c: u8) -> (bool, bool) {
    let mut w = false;
    let mut b = false;
    for r in 0..8 {
        let p = pos.board[(r * 8 + file_c) as usize];
        if p < 0 {
            continue;
        }
        if type_of(p) == 0 {
            if color_of(p) == WHITE {
                w = true;
            } else {
                b = true;
            }
        }
    }
    (w, b)
}

fn pawn_attacks_square(color: u8, pos: &Position, target_sq: u8) -> bool {
    let tr = rank_of(target_sq) as i8;
    let tc = file_of(target_sq) as i8;
    let pr = if color == WHITE { tr - 1 } else { tr + 1 };
    if (0..8).contains(&pr) {
        for dc in [-1i8, 1] {
            let fc = tc + dc;
            if (0..8).contains(&fc) {
                let p = pos.board[(pr * 8 + fc) as usize];
                if p >= 0 && type_of(p) == 0 && color_of(p) == color {
                    return true;
                }
            }
        }
    }
    false
}

fn enemy_pawn_can_attack(enemy_color: u8, pos: &Position, target_sq: u8) -> bool {
    let tr = rank_of(target_sq) as i8;
    let tc = file_of(target_sq) as i8;
    let pr = if enemy_color == WHITE { tr + 1 } else { tr - 1 };
    if (0..8).contains(&pr) {
        for dc in [-1i8, 1] {
            let fc = tc + dc;
            if (0..8).contains(&fc) {
                let p = pos.board[(pr * 8 + fc) as usize];
                if p >= 0 && type_of(p) == 0 && color_of(p) == enemy_color {
                    return true;
                }
            }
        }
    }
    false
}

fn king_shield(king_sq: i8, color: u8, pos: &Position) -> i32 {
    if king_sq < 0 {
        return 0;
    }
    let r = rank_of(king_sq as u8) as i8;
    let c = file_of(king_sq as u8) as i8;
    let dr = if color == WHITE { 1 } else { -1 };
    let rr = r + dr;
    if !(0..8).contains(&rr) {
        return 0;
    }
    let mut cnt = 0;
    for dc in [-1i8, 0, 1] {
        let cc = c + dc;
        if (0..8).contains(&cc) {
            let p = pos.board[(rr * 8 + cc) as usize];
            if p >= 0 && type_of(p) == 0 && color_of(p) == color {
                cnt += 1;
            }
        }
    }
    cnt
}

/// White-centric evaluation.
pub fn evaluate(pos: &Position) -> i32 {
    let et = endgame_t(pos);
    let mut score = 0i32;
    let mut w_bishops = 0i32;
    let mut b_bishops = 0i32;
    let mut w_rooks = Vec::new();
    let mut b_rooks = Vec::new();
    let mut w_knights = Vec::new();
    let mut b_knights = Vec::new();
    let mut w_king = -1i8;
    let mut b_king = -1i8;

    for (sq, &p) in pos.board.iter().enumerate() {
        if p < 0 {
            continue;
        }
        let pt = type_of(p);
        let val = PIECE_VALUE[pt as usize];
        let c = color_of(p);
        score += if c == WHITE { val } else { -val };
        let pst = pst_value(pt, sq as u8, c, et);
        score += if c == WHITE { pst } else { -pst };

        match pt {
            2 => {
                if c == WHITE {
                    w_bishops += 1;
                } else {
                    b_bishops += 1;
                }
            }
            3 => {
                if c == WHITE {
                    w_rooks.push(sq as u8);
                } else {
                    b_rooks.push(sq as u8);
                }
            }
            1 => {
                if c == WHITE {
                    w_knights.push(sq as u8);
                } else {
                    b_knights.push(sq as u8);
                }
            }
            5 => {
                if c == WHITE {
                    w_king = sq as i8;
                } else {
                    b_king = sq as i8;
                }
            }
            _ => {}
        }
    }

    score += pawn_structure_score(pos);

    if pos.fullmove <= 10 {
        let center = [
            ('d', 4),
            ('e', 4),
            ('c', 4),
            ('f', 4),
            ('d', 5),
            ('e', 5),
        ];
        for (sq, &p) in pos.board.iter().enumerate() {
            if p < 0 || type_of(p) != 0 {
                continue;
            }
            let f = (b'a' + file_of(sq as u8)) as char;
            let r = rank_of(sq as u8) + 1;
            if center.contains(&(f, r)) {
                score += if color_of(p) == WHITE { 45 } else { -45 };
            }
            if matches!((f, r), ('e', 4) | ('d', 4) | ('e', 5) | ('d', 5)) {
                score += if color_of(p) == WHITE { 25 } else { -25 };
            }
        }
        for (sq, &p) in pos.board.iter().enumerate() {
            if p < 0 {
                continue;
            }
            let c = color_of(p);
            let pt = type_of(p);
            if pt == 1 || pt == 2 {
                let home_rank = if c == WHITE { 0 } else { 7 };
                if rank_of(sq as u8) != home_rank {
                    score += if c == WHITE { 8 } else { -8 };
                }
            }
        }
        let bad_pawn_squares = [
            ('a', 3),
            ('h', 3),
            ('a', 6),
            ('h', 6),
            ('c', 3),
            ('f', 3),
            ('c', 6),
            ('f', 6),
        ];
        for (sq, &p) in pos.board.iter().enumerate() {
            if p < 0 || type_of(p) != 0 {
                continue;
            }
            let f = (b'a' + file_of(sq as u8)) as char;
            let r = rank_of(sq as u8) + 1;
            if bad_pawn_squares.contains(&(f, r)) {
                score -= if color_of(p) == WHITE { 35 } else { -35 };
            }
        }
    }

    if w_bishops >= 2 {
        score += 30;
    }
    if b_bishops >= 2 {
        score -= 30;
    }

    for sq in w_rooks {
        let (w, b) = file_pawns(pos, file_of(sq));
        if !w {
            score += 10;
            if !b {
                score += 10;
            }
        }
    }
    for sq in b_rooks {
        let (w, b) = file_pawns(pos, file_of(sq));
        if !b {
            score -= 10;
            if !w {
                score -= 10;
            }
        }
    }

    for sq in w_knights {
        if rank_of(sq) >= 3
            && pawn_attacks_square(WHITE, pos, sq)
            && !enemy_pawn_can_attack(1, pos, sq)
        {
            score += 15;
        }
    }
    for sq in b_knights {
        if rank_of(sq) <= 4
            && pawn_attacks_square(BLACK, pos, sq)
            && !enemy_pawn_can_attack(0, pos, sq)
        {
            score -= 15;
        }
    }

    score += 8 * (king_shield(w_king, WHITE, pos) - king_shield(b_king, BLACK, pos));
    score
}
