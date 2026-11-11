//! Static Exchange Evaluation (mirrors engine/see.py).

use crate::engine::bitboard::pop_lsb;
use crate::engine::position::{color_of, type_of, Move, Position, BLACK, WHITE};

pub const PIECE_VALUE: [i32; 6] = [100, 320, 330, 500, 900, 20_000];

fn attacker_list(pos: &Position, target_sq: u8, side: u8) -> Vec<(i32, u8)> {
    let at = pos.attackers_to(target_sq, side);
    let mut out = Vec::new();
    let mut x = at;
    while x != 0 {
        let (sq, rest) = pop_lsb(x);
        x = rest;
        let piece = pos.board[sq as usize];
        if piece >= 0 && color_of(piece) == side {
            out.push((PIECE_VALUE[type_of(piece) as usize], sq));
        }
    }
    out.sort_unstable();
    out
}

pub fn see(pos: &Position, mv: Move) -> i32 {
    if !mv.is_ep && pos.board[mv.to_sq as usize] < 0 {
        return 0;
    }

    let captured_val = if mv.is_ep {
        PIECE_VALUE[0]
    } else {
        PIECE_VALUE[type_of(pos.board[mv.to_sq as usize]) as usize]
    };

    let mut gain = [0i32; 32];
    gain[0] = captured_val;

    let side = pos.side;
    let target = mv.to_sq;

    let moving_piece = pos.board[mv.from_sq as usize];
    if moving_piece < 0 {
        return 0;
    }

    let mut gain_idx = 0usize;
    let mut attackers_w = attacker_list(pos, target, WHITE);
    let mut attackers_b = attacker_list(pos, target, BLACK);

    let cur_side = side;
    if cur_side == WHITE {
        attackers_w.retain(|&(_, s)| s != mv.from_sq);
    } else {
        attackers_b.retain(|&(_, s)| s != mv.from_sq);
    }

    let cur_val = PIECE_VALUE[type_of(moving_piece) as usize];
    gain_idx += 1;
    gain[gain_idx] = gain[gain_idx - 1] - cur_val;

    let mut side = 1 - cur_side;
    loop {
        let list = if side == WHITE {
            &mut attackers_w
        } else {
            &mut attackers_b
        };
        if list.is_empty() {
            break;
        }
        let (v, _s) = list.remove(0);
        gain_idx += 1;
        gain[gain_idx] = gain[gain_idx - 1] - v;
        side = 1 - side;
    }

    for i in (0..gain_idx).rev() {
        gain[i] = gain[i].max(-gain[i + 1]);
    }
    gain[0]
}

pub fn is_capture(pos: &Position, mv: Move) -> bool {
    if mv.is_ep {
        return true;
    }
    pos.board[mv.to_sq as usize] >= 0
}
