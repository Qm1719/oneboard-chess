//! Bitboard position, legal move generation, push/pop (mirrors engine/position.py).

use crate::engine::bitboard::{
    self, bb, iter_bits, pawn_attacks, sliding_attacks, DIAG_DIRS, ORTHO_DIRS,
};
use crate::engine::zobrist::{Z_CASTLE, Z_EPFILE, Z_PIECE, Z_TURN};

pub const WHITE: u8 = 0;
pub const BLACK: u8 = 1;

pub const WP: i8 = 0;
pub const WN: i8 = 1;
pub const WB: i8 = 2;
pub const WR: i8 = 3;
pub const WQ: i8 = 4;
pub const WK: i8 = 5;
pub const BP: i8 = 6;
pub const BN: i8 = 7;
pub const BB: i8 = 8;
pub const BR: i8 = 9;
pub const BQ: i8 = 10;
pub const BK: i8 = 11;

pub const START_FEN: &str = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";

pub fn color_of(piece: i8) -> u8 {
    if piece < 6 {
        WHITE
    } else {
        BLACK
    }
}

pub fn type_of(piece: i8) -> u8 {
    (piece % 6) as u8
}

fn piece_from_char(ch: char) -> Option<i8> {
    match ch {
        'P' => Some(WP),
        'N' => Some(WN),
        'B' => Some(WB),
        'R' => Some(WR),
        'Q' => Some(WQ),
        'K' => Some(WK),
        'p' => Some(BP),
        'n' => Some(BN),
        'b' => Some(BB),
        'r' => Some(BR),
        'q' => Some(BQ),
        'k' => Some(BK),
        _ => None,
    }
}

fn char_from_piece(piece: i8) -> char {
    match piece {
        WP => 'P',
        WN => 'N',
        WB => 'B',
        WR => 'R',
        WQ => 'Q',
        WK => 'K',
        BP => 'p',
        BN => 'n',
        BB => 'b',
        BR => 'r',
        BQ => 'q',
        BK => 'k',
        _ => '?',
    }
}

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub struct Move {
    pub from_sq: u8,
    pub to_sq: u8,
    pub promo: Option<u8>,
    pub is_ep: bool,
    pub is_castle: bool,
}

impl Move {
    pub fn uci(&self) -> String {
        fn name(sq: u8) -> String {
            format!(
                "{}{}",
                (b'a' + bitboard::file_of(sq)) as char,
                bitboard::rank_of(sq) + 1
            )
        }
        let mut s = format!("{}{}", name(self.from_sq), name(self.to_sq));
        if let Some(p) = self.promo {
            let ch = match p {
                1 => 'n',
                2 => 'b',
                3 => 'r',
                4 => 'q',
                _ => 'q',
            };
            s.push(ch);
        }
        s
    }
}

#[derive(Clone, Copy, Debug)]
pub struct NullUndo {
    pub ep_sq: Option<u8>,
    pub halfmove: u16,
    pub fullmove: u16,
    pub key: u64,
}

#[derive(Clone, Copy, Debug)]
pub struct Undo {
    pub mv: Move,
    pub moved_piece: i8,
    pub captured: Option<i8>,
    pub captured_sq: Option<u8>,
    pub ep_sq: Option<u8>,
    pub castle: u8,
    pub halfmove: u16,
    pub fullmove: u16,
    pub key: u64,
    pub rook_move: Option<(i8, u8, u8)>,
}

pub struct Position {
    pub bb: [u64; 12],
    pub occ_w: u64,
    pub occ_b: u64,
    pub occ: u64,
    pub side: u8,
    pub castle: u8,
    pub ep_sq: Option<u8>,
    pub halfmove: u16,
    pub fullmove: u16,
    pub board: [i8; 64],
    pub key: u64,
}

impl Position {
    pub fn new() -> Self {
        Self {
            bb: [0; 12],
            occ_w: 0,
            occ_b: 0,
            occ: 0,
            side: WHITE,
            castle: 0,
            ep_sq: None,
            halfmove: 0,
            fullmove: 1,
            board: [-1; 64],
            key: 0,
        }
    }

    pub fn from_fen(fen: &str) -> Result<Self, String> {
        let mut p = Self::new();
        let parts: Vec<&str> = fen.split_whitespace().collect();
        if parts.is_empty() {
            return Err("empty fen".into());
        }
        let rows: Vec<&str> = parts[0].split('/').collect();
        let mut sq = 56i32;
        for row in rows {
            let mut f = 0i32;
            for ch in row.chars() {
                if ch.is_ascii_digit() {
                    f += ch.to_digit(10).unwrap() as i32;
                } else {
                    let piece = piece_from_char(ch).ok_or_else(|| format!("bad piece {ch}"))?;
                    let s = (sq + f) as u8;
                    p.put(piece, s);
                    f += 1;
                }
            }
            sq -= 8;
        }

        p.side = if parts.get(1) == Some(&"w") {
            WHITE
        } else {
            BLACK
        };
        p.castle = 0;
        if let Some(c) = parts.get(2) {
            if c.contains('K') {
                p.castle |= 1;
            }
            if c.contains('Q') {
                p.castle |= 2;
            }
            if c.contains('k') {
                p.castle |= 4;
            }
            if c.contains('q') {
                p.castle |= 8;
            }
        }
        p.ep_sq = None;
        if let Some(ep) = parts.get(3) {
            if *ep != "-" && ep.len() >= 2 {
                let file = ep.as_bytes()[0];
                let rank: u8 = ep[1..].parse().map_err(|_| "bad ep rank")?;
                if (b'a'..=b'h').contains(&file) && (1..=8).contains(&rank) {
                    let f = (file - b'a') as u8;
                    let r = rank - 1;
                    p.ep_sq = Some(r * 8 + f);
                }
            }
        }
        p.halfmove = parts.get(4).and_then(|s| s.parse().ok()).unwrap_or(0);
        p.fullmove = parts.get(5).and_then(|s| s.parse().ok()).unwrap_or(1);
        p.recalc_occ();
        p.key = p.compute_key();
        Ok(p)
    }

    pub fn to_fen(&self) -> String {
        let mut rows = Vec::new();
        for r in (0..8).rev() {
            let mut empty = 0u8;
            let mut s = String::new();
            for c in 0..8 {
                let sq = r * 8 + c;
                let p = self.board[sq as usize];
                if p < 0 {
                    empty += 1;
                } else {
                    if empty > 0 {
                        s.push_str(&empty.to_string());
                        empty = 0;
                    }
                    s.push(char_from_piece(p));
                }
            }
            if empty > 0 {
                s.push_str(&empty.to_string());
            }
            rows.push(s);
        }
        let placement = rows.join("/");
        let stm = if self.side == WHITE { "w" } else { "b" };
        let mut castle = String::new();
        if self.castle & 1 != 0 {
            castle.push('K');
        }
        if self.castle & 2 != 0 {
            castle.push('Q');
        }
        if self.castle & 4 != 0 {
            castle.push('k');
        }
        if self.castle & 8 != 0 {
            castle.push('q');
        }
        if castle.is_empty() {
            castle.push('-');
        }
        let ep = if let Some(sq) = self.ep_sq {
            format!(
                "{}{}",
                (b'a' + bitboard::file_of(sq)) as char,
                bitboard::rank_of(sq) + 1
            )
        } else {
            "-".to_string()
        };
        format!(
            "{} {} {} {} {} {}",
            placement, stm, castle, ep, self.halfmove, self.fullmove
        )
    }

    fn recalc_occ(&mut self) {
        self.occ_w = 0;
        self.occ_b = 0;
        for i in 0..6 {
            self.occ_w |= self.bb[i];
            self.occ_b |= self.bb[i + 6];
        }
        self.occ = self.occ_w | self.occ_b;
    }

    fn compute_key(&self) -> u64 {
        let mut k = 0u64;
        for piece in 0..12 {
            let mut x = self.bb[piece];
            while x != 0 {
                let (s, rest) = bitboard::pop_lsb(x);
                k ^= Z_PIECE[piece][s as usize];
                x = rest;
            }
        }
        if self.side == BLACK {
            k ^= Z_TURN;
        }
        k ^= Z_CASTLE[self.castle as usize];
        let ep_idx = if self.ep_sq.is_none() {
            8
        } else {
            bitboard::file_of(self.ep_sq.unwrap()) as usize
        };
        k ^= Z_EPFILE[ep_idx];
        k
    }

    fn put(&mut self, piece: i8, sq: u8) {
        self.bb[piece as usize] |= bb(sq);
        self.board[sq as usize] = piece;
    }

    fn remove(&mut self, piece: i8, sq: u8) {
        self.bb[piece as usize] ^= bb(sq);
        self.board[sq as usize] = -1;
    }

    fn move_piece(&mut self, piece: i8, fr: u8, to: u8) {
        self.bb[piece as usize] ^= bb(fr) | bb(to);
        self.board[fr as usize] = -1;
        self.board[to as usize] = piece;
    }

    pub fn king_sq(&self, side: u8) -> u8 {
        let k = if side == WHITE {
            self.bb[WK as usize]
        } else {
            self.bb[BK as usize]
        };
        if k == 0 {
            return 64;
        }
        k.trailing_zeros() as u8
    }

    fn enemy_king_bb(&self, side: u8) -> u64 {
        if side == WHITE {
            self.bb[BK as usize]
        } else {
            self.bb[WK as usize]
        }
    }

    pub fn attackers_to(&self, sq: u8, by_side: u8) -> u64 {
        if sq >= 64 {
            return 0;
        }
        let occ = self.occ;
        let mut att = 0u64;

        if by_side == WHITE {
            att |= pawn_attacks(BLACK, sq) & self.bb[WP as usize];
        } else {
            att |= pawn_attacks(WHITE, sq) & self.bb[BP as usize];
        }

        if by_side == WHITE {
            att |= bitboard::knight_attacks(sq) & self.bb[WN as usize];
            att |= bitboard::king_attacks(sq) & self.bb[WK as usize];
            let bishops = self.bb[WB as usize] | self.bb[WQ as usize];
            let rooks = self.bb[WR as usize] | self.bb[WQ as usize];
            att |= sliding_attacks(sq, occ, &DIAG_DIRS) & bishops;
            att |= sliding_attacks(sq, occ, &ORTHO_DIRS) & rooks;
        } else {
            att |= bitboard::knight_attacks(sq) & self.bb[BN as usize];
            att |= bitboard::king_attacks(sq) & self.bb[BK as usize];
            let bishops = self.bb[BB as usize] | self.bb[BQ as usize];
            let rooks = self.bb[BR as usize] | self.bb[BQ as usize];
            att |= sliding_attacks(sq, occ, &DIAG_DIRS) & bishops;
            att |= sliding_attacks(sq, occ, &ORTHO_DIRS) & rooks;
        }
        att
    }

    pub fn in_check(&self, side: Option<u8>) -> bool {
        let side = side.unwrap_or(self.side);
        let ksq = self.king_sq(side);
        if ksq >= 64 {
            return false;
        }
        let enemy = if side == WHITE { BLACK } else { WHITE };
        self.attackers_to(ksq, enemy) != 0
    }

    fn pseudo_moves(&self) -> Vec<Move> {
        let mut out = Vec::new();
        let side = self.side;
        let us_occ = if side == WHITE { self.occ_w } else { self.occ_b };
        let them_occ = if side == WHITE { self.occ_b } else { self.occ_w };
        let enemy_king = self.enemy_king_bb(side);
        let to_mask = !us_occ & !enemy_king;
        let cap_mask = them_occ & !enemy_king;
        let occ = self.occ;

        if side == WHITE {
            for fr in iter_bits(self.bb[WP as usize]) {
                let r = bitboard::rank_of(fr);
                let one = fr + 8;
                if one < 64 && self.board[one as usize] == -1 {
                    if r == 6 {
                        for promo in 1..=4 {
                            out.push(Move {
                                from_sq: fr,
                                to_sq: one,
                                promo: Some(promo),
                                is_ep: false,
                                is_castle: false,
                            });
                        }
                    } else {
                        out.push(Move {
                            from_sq: fr,
                            to_sq: one,
                            promo: None,
                            is_ep: false,
                            is_castle: false,
                        });
                        if r == 1 {
                            let two = fr + 16;
                            if self.board[two as usize] == -1 {
                                out.push(Move {
                                    from_sq: fr,
                                    to_sq: two,
                                    promo: None,
                                    is_ep: false,
                                    is_castle: false,
                                });
                            }
                        }
                    }
                }
                let caps = pawn_attacks(WHITE, fr) & cap_mask;
                for to in iter_bits(caps) {
                    if r == 6 {
                        for promo in 1..=4 {
                            out.push(Move {
                                from_sq: fr,
                                to_sq: to,
                                promo: Some(promo),
                                is_ep: false,
                                is_castle: false,
                            });
                        }
                    } else {
                        out.push(Move {
                            from_sq: fr,
                            to_sq: to,
                            promo: None,
                            is_ep: false,
                            is_castle: false,
                        });
                    }
                }
                if let Some(ep) = self.ep_sq {
                    if pawn_attacks(WHITE, fr) & bb(ep) != 0 {
                        out.push(Move {
                            from_sq: fr,
                            to_sq: ep,
                            promo: None,
                            is_ep: true,
                            is_castle: false,
                        });
                    }
                }
            }
        } else {
            for fr in iter_bits(self.bb[BP as usize]) {
                let r = bitboard::rank_of(fr);
                let one = fr.wrapping_sub(8);
                if one < 64 && self.board[one as usize] == -1 {
                    if r == 1 {
                        for promo in 1..=4 {
                            out.push(Move {
                                from_sq: fr,
                                to_sq: one,
                                promo: Some(promo),
                                is_ep: false,
                                is_castle: false,
                            });
                        }
                    } else {
                        out.push(Move {
                            from_sq: fr,
                            to_sq: one,
                            promo: None,
                            is_ep: false,
                            is_castle: false,
                        });
                        if r == 6 {
                            let two = fr.wrapping_sub(16);
                            if self.board[two as usize] == -1 {
                                out.push(Move {
                                    from_sq: fr,
                                    to_sq: two,
                                    promo: None,
                                    is_ep: false,
                                    is_castle: false,
                                });
                            }
                        }
                    }
                }
                let caps = pawn_attacks(BLACK, fr) & cap_mask;
                for to in iter_bits(caps) {
                    if r == 1 {
                        for promo in 1..=4 {
                            out.push(Move {
                                from_sq: fr,
                                to_sq: to,
                                promo: Some(promo),
                                is_ep: false,
                                is_castle: false,
                            });
                        }
                    } else {
                        out.push(Move {
                            from_sq: fr,
                            to_sq: to,
                            promo: None,
                            is_ep: false,
                            is_castle: false,
                        });
                    }
                }
                if let Some(ep) = self.ep_sq {
                    if pawn_attacks(BLACK, fr) & bb(ep) != 0 {
                        out.push(Move {
                            from_sq: fr,
                            to_sq: ep,
                            promo: None,
                            is_ep: true,
                            is_castle: false,
                        });
                    }
                }
            }
        }

        let knights = if side == WHITE {
            self.bb[WN as usize]
        } else {
            self.bb[BN as usize]
        };
        for fr in iter_bits(knights) {
            for to in iter_bits(bitboard::knight_attacks(fr) & to_mask) {
                out.push(Move {
                    from_sq: fr,
                    to_sq: to,
                    promo: None,
                    is_ep: false,
                    is_castle: false,
                });
            }
        }

        let bishops = if side == WHITE {
            self.bb[WB as usize]
        } else {
            self.bb[BB as usize]
        };
        for fr in iter_bits(bishops) {
            for to in iter_bits(sliding_attacks(fr, occ, &DIAG_DIRS) & to_mask) {
                out.push(Move {
                    from_sq: fr,
                    to_sq: to,
                    promo: None,
                    is_ep: false,
                    is_castle: false,
                });
            }
        }

        let rooks = if side == WHITE {
            self.bb[WR as usize]
        } else {
            self.bb[BR as usize]
        };
        for fr in iter_bits(rooks) {
            for to in iter_bits(sliding_attacks(fr, occ, &ORTHO_DIRS) & to_mask) {
                out.push(Move {
                    from_sq: fr,
                    to_sq: to,
                    promo: None,
                    is_ep: false,
                    is_castle: false,
                });
            }
        }

        let queens = if side == WHITE {
            self.bb[WQ as usize]
        } else {
            self.bb[BQ as usize]
        };
        for fr in iter_bits(queens) {
            let targets = sliding_attacks(fr, occ, &DIAG_DIRS)
                | sliding_attacks(fr, occ, &ORTHO_DIRS);
            for to in iter_bits(targets & to_mask) {
                out.push(Move {
                    from_sq: fr,
                    to_sq: to,
                    promo: None,
                    is_ep: false,
                    is_castle: false,
                });
            }
        }

        let ksq = self.king_sq(side);
        for to in iter_bits(bitboard::king_attacks(ksq) & to_mask) {
            out.push(Move {
                from_sq: ksq,
                to_sq: to,
                promo: None,
                is_ep: false,
                is_castle: false,
            });
        }

        if side == WHITE && ksq == 4 && !self.in_check(Some(WHITE)) {
            if self.castle & 1 != 0
                && self.board[5] == -1
                && self.board[6] == -1
                && self.attackers_to(5, BLACK) == 0
                && self.attackers_to(6, BLACK) == 0
            {
                out.push(Move {
                    from_sq: 4,
                    to_sq: 6,
                    promo: None,
                    is_ep: false,
                    is_castle: true,
                });
            }
            if self.castle & 2 != 0
                && self.board[3] == -1
                && self.board[2] == -1
                && self.board[1] == -1
                && self.attackers_to(3, BLACK) == 0
                && self.attackers_to(2, BLACK) == 0
            {
                out.push(Move {
                    from_sq: 4,
                    to_sq: 2,
                    promo: None,
                    is_ep: false,
                    is_castle: true,
                });
            }
        }
        if side == BLACK && ksq == 60 && !self.in_check(Some(BLACK)) {
            if self.castle & 4 != 0
                && self.board[61] == -1
                && self.board[62] == -1
                && self.attackers_to(61, WHITE) == 0
                && self.attackers_to(62, WHITE) == 0
            {
                out.push(Move {
                    from_sq: 60,
                    to_sq: 62,
                    promo: None,
                    is_ep: false,
                    is_castle: true,
                });
            }
            if self.castle & 8 != 0
                && self.board[59] == -1
                && self.board[58] == -1
                && self.board[57] == -1
                && self.attackers_to(59, WHITE) == 0
                && self.attackers_to(58, WHITE) == 0
            {
                out.push(Move {
                    from_sq: 60,
                    to_sq: 58,
                    promo: None,
                    is_ep: false,
                    is_castle: true,
                });
            }
        }

        out
    }

    pub fn legal_moves(&self) -> Vec<Move> {
        let mover = self.side;
        self.pseudo_moves()
            .into_iter()
            .filter(|mv| {
                let mut p = self.clone_for_push();
                let u = p.push(*mv);
                // Match Python: after push, side flips; verify the mover's king is not in check.
                let ok = !p.in_check(Some(mover));
                p.pop(u);
                ok
            })
            .collect()
    }

    fn pseudo_captures(&self) -> Vec<Move> {
        let mut out = Vec::new();
        let side = self.side;
        let them_occ = if side == WHITE { self.occ_b } else { self.occ_w };
        let cap_mask = them_occ & !self.enemy_king_bb(side);
        let occ = self.occ;

        if side == WHITE {
            for fr in iter_bits(self.bb[WP as usize]) {
                let r = bitboard::rank_of(fr);
                for to in iter_bits(pawn_attacks(WHITE, fr) & cap_mask) {
                    if r == 6 {
                        for promo in 1..=4 {
                            out.push(Move {
                                from_sq: fr,
                                to_sq: to,
                                promo: Some(promo),
                                is_ep: false,
                                is_castle: false,
                            });
                        }
                    } else {
                        out.push(Move {
                            from_sq: fr,
                            to_sq: to,
                            promo: None,
                            is_ep: false,
                            is_castle: false,
                        });
                    }
                }
                if let Some(ep) = self.ep_sq {
                    if pawn_attacks(WHITE, fr) & bb(ep) != 0 {
                        out.push(Move {
                            from_sq: fr,
                            to_sq: ep,
                            promo: None,
                            is_ep: true,
                            is_castle: false,
                        });
                    }
                }
            }
        } else {
            for fr in iter_bits(self.bb[BP as usize]) {
                let r = bitboard::rank_of(fr);
                for to in iter_bits(pawn_attacks(BLACK, fr) & cap_mask) {
                    if r == 1 {
                        for promo in 1..=4 {
                            out.push(Move {
                                from_sq: fr,
                                to_sq: to,
                                promo: Some(promo),
                                is_ep: false,
                                is_castle: false,
                            });
                        }
                    } else {
                        out.push(Move {
                            from_sq: fr,
                            to_sq: to,
                            promo: None,
                            is_ep: false,
                            is_castle: false,
                        });
                    }
                }
                if let Some(ep) = self.ep_sq {
                    if pawn_attacks(BLACK, fr) & bb(ep) != 0 {
                        out.push(Move {
                            from_sq: fr,
                            to_sq: ep,
                            promo: None,
                            is_ep: true,
                            is_castle: false,
                        });
                    }
                }
            }
        }

        let knights = if side == WHITE {
            self.bb[WN as usize]
        } else {
            self.bb[BN as usize]
        };
        for fr in iter_bits(knights) {
            for to in iter_bits(bitboard::knight_attacks(fr) & cap_mask) {
                out.push(Move {
                    from_sq: fr,
                    to_sq: to,
                    promo: None,
                    is_ep: false,
                    is_castle: false,
                });
            }
        }

        let bishops = if side == WHITE {
            self.bb[WB as usize]
        } else {
            self.bb[BB as usize]
        };
        for fr in iter_bits(bishops) {
            for to in iter_bits(sliding_attacks(fr, occ, &DIAG_DIRS) & cap_mask) {
                out.push(Move {
                    from_sq: fr,
                    to_sq: to,
                    promo: None,
                    is_ep: false,
                    is_castle: false,
                });
            }
        }

        let rooks = if side == WHITE {
            self.bb[WR as usize]
        } else {
            self.bb[BR as usize]
        };
        for fr in iter_bits(rooks) {
            for to in iter_bits(sliding_attacks(fr, occ, &ORTHO_DIRS) & cap_mask) {
                out.push(Move {
                    from_sq: fr,
                    to_sq: to,
                    promo: None,
                    is_ep: false,
                    is_castle: false,
                });
            }
        }

        let queens = if side == WHITE {
            self.bb[WQ as usize]
        } else {
            self.bb[BQ as usize]
        };
        for fr in iter_bits(queens) {
            let targets = sliding_attacks(fr, occ, &DIAG_DIRS)
                | sliding_attacks(fr, occ, &ORTHO_DIRS);
            for to in iter_bits(targets & cap_mask) {
                out.push(Move {
                    from_sq: fr,
                    to_sq: to,
                    promo: None,
                    is_ep: false,
                    is_castle: false,
                });
            }
        }

        let ksq = self.king_sq(side);
        for to in iter_bits(bitboard::king_attacks(ksq) & cap_mask) {
            out.push(Move {
                from_sq: ksq,
                to_sq: to,
                promo: None,
                is_ep: false,
                is_castle: false,
            });
        }

        out
    }

    pub fn legal_captures(&self) -> Vec<Move> {
        let mover = self.side;
        self.pseudo_captures()
            .into_iter()
            .filter(|mv| {
                let mut p = self.clone_for_push();
                let u = p.push(*mv);
                let ok = !p.in_check(Some(mover));
                p.pop(u);
                ok
            })
            .collect()
    }

    fn clone_for_push(&self) -> Self {
        Self {
            bb: self.bb,
            occ_w: self.occ_w,
            occ_b: self.occ_b,
            occ: self.occ,
            side: self.side,
            castle: self.castle,
            ep_sq: self.ep_sq,
            halfmove: self.halfmove,
            fullmove: self.fullmove,
            board: self.board,
            key: self.key,
        }
    }

    pub fn push(&mut self, mv: Move) -> Undo {
        let captured = self.board[mv.to_sq as usize];
        let piece = self.board[mv.from_sq as usize];
        assert!(piece != -1);

        let undo = Undo {
            mv,
            moved_piece: piece,
            captured: None,
            captured_sq: None,
            ep_sq: self.ep_sq,
            castle: self.castle,
            halfmove: self.halfmove,
            fullmove: self.fullmove,
            key: self.key,
            rook_move: None,
        };

        let old_ep_idx = if self.ep_sq.is_none() {
            8
        } else {
            bitboard::file_of(self.ep_sq.unwrap()) as usize
        };
        self.key ^= Z_EPFILE[old_ep_idx];
        self.ep_sq = None;

        if mv.is_ep {
            let cap_sq = if self.side == WHITE {
                mv.to_sq - 8
            } else {
                mv.to_sq + 8
            };
            let cap_piece = self.board[cap_sq as usize];
            self.remove(cap_piece, cap_sq);
            self.key ^= Z_PIECE[cap_piece as usize][cap_sq as usize];
            let mut u = undo;
            u.captured = Some(cap_piece);
            u.captured_sq = Some(cap_sq);
            return self.push_finish(mv, piece, u, captured);
        }

        let mut u = undo;
        if captured != -1 {
            u.captured = Some(captured);
            u.captured_sq = Some(mv.to_sq);
            self.remove(captured, mv.to_sq);
            self.key ^= Z_PIECE[captured as usize][mv.to_sq as usize];
        }

        self.push_finish(mv, piece, u, captured)
    }

    fn push_finish(&mut self, mv: Move, mut piece: i8, mut u: Undo, captured: i8) -> Undo {
        self.move_piece(piece, mv.from_sq, mv.to_sq);
        self.key ^= Z_PIECE[piece as usize][mv.from_sq as usize]
            ^ Z_PIECE[piece as usize][mv.to_sq as usize];

        if let Some(promo) = mv.promo {
            let new_piece = if self.side == WHITE {
                promo as i8
            } else {
                promo as i8 + 6
            };
            self.remove(piece, mv.to_sq);
            self.key ^= Z_PIECE[piece as usize][mv.to_sq as usize];
            self.put(new_piece, mv.to_sq);
            self.key ^= Z_PIECE[new_piece as usize][mv.to_sq as usize];
            piece = new_piece;
        }

        if mv.is_castle {
            if self.side == WHITE {
                let (rook_from, rook_to) = if mv.to_sq == 6 { (7, 5) } else { (0, 3) };
                let rook = self.board[rook_from as usize];
                self.move_piece(rook, rook_from, rook_to);
                self.key ^= Z_PIECE[rook as usize][rook_from as usize]
                    ^ Z_PIECE[rook as usize][rook_to as usize];
                u.rook_move = Some((rook, rook_from, rook_to));
            } else {
                let (rook_from, rook_to) = if mv.to_sq == 62 { (63, 61) } else { (56, 59) };
                let rook = self.board[rook_from as usize];
                self.move_piece(rook, rook_from, rook_to);
                self.key ^= Z_PIECE[rook as usize][rook_from as usize]
                    ^ Z_PIECE[rook as usize][rook_to as usize];
                u.rook_move = Some((rook, rook_from, rook_to));
            }
        }

        let old_castle = self.castle;
        if mv.from_sq == 4 || mv.to_sq == 4 {
            self.castle &= !3;
        }
        if mv.from_sq == 60 || mv.to_sq == 60 {
            self.castle &= !12;
        }
        if mv.from_sq == 0 || mv.to_sq == 0 {
            self.castle &= !2;
        }
        if mv.from_sq == 7 || mv.to_sq == 7 {
            self.castle &= !1;
        }
        if mv.from_sq == 56 || mv.to_sq == 56 {
            self.castle &= !8;
        }
        if mv.from_sq == 63 || mv.to_sq == 63 {
            self.castle &= !4;
        }
        if self.castle != old_castle {
            self.key ^= Z_CASTLE[old_castle as usize] ^ Z_CASTLE[self.castle as usize];
        }

        if (piece == WP || piece == BP)
            && (mv.to_sq as i16 - mv.from_sq as i16).unsigned_abs() == 16
        {
            self.ep_sq = Some(((mv.from_sq as u16 + mv.to_sq as u16) / 2) as u8);
        }
        let new_ep_idx = if self.ep_sq.is_none() {
            8
        } else {
            bitboard::file_of(self.ep_sq.unwrap()) as usize
        };
        self.key ^= Z_EPFILE[new_ep_idx];

        if piece == WP || piece == BP || captured != -1 || mv.is_ep {
            self.halfmove = 0;
        } else {
            self.halfmove += 1;
        }
        if self.side == BLACK {
            self.fullmove += 1;
        }

        self.side ^= 1;
        self.key ^= Z_TURN;
        self.recalc_occ();
        u
    }

    /// Non-pawn material for side (knights, bishops, rooks, queens).
    pub fn non_pawn_material(&self, side: u8) -> i32 {
        let mut n = 0;
        for &p in &self.board {
            if p < 0 {
                continue;
            }
            let stm = (side == WHITE && p < 6) || (side == BLACK && p >= 6);
            if !stm {
                continue;
            }
            let pt = p % 6;
            if pt != 0 && pt != 5 {
                n += 1;
            }
        }
        n
    }

    /// Pass the turn (Stockfish-style null move).
    pub fn push_null(&mut self) -> NullUndo {
        let old_ep_idx = if self.ep_sq.is_none() {
            8
        } else {
            bitboard::file_of(self.ep_sq.unwrap()) as usize
        };
        self.key ^= Z_EPFILE[old_ep_idx];
        let u = NullUndo {
            ep_sq: self.ep_sq,
            halfmove: self.halfmove,
            fullmove: self.fullmove,
            key: self.key,
        };
        self.ep_sq = None;
        self.key ^= Z_EPFILE[8];
        self.halfmove += 1;
        if self.side == BLACK {
            self.fullmove += 1;
        }
        self.side ^= 1;
        self.key ^= Z_TURN;
        u
    }

    pub fn pop_null(&mut self, u: NullUndo) {
        self.side ^= 1;
        self.ep_sq = u.ep_sq;
        self.halfmove = u.halfmove;
        self.fullmove = u.fullmove;
        self.key = u.key;
    }

    pub fn pop(&mut self, u: Undo) {
        self.side ^= 1;
        self.ep_sq = u.ep_sq;
        self.castle = u.castle;
        self.halfmove = u.halfmove;
        self.fullmove = u.fullmove;
        self.key = u.key;

        let mv = u.mv;

        if let Some((rook, rf, rt)) = u.rook_move {
            self.move_piece(rook, rt, rf);
        }

        let moved_piece = u.moved_piece;
        if mv.promo.is_some() {
            let cur_piece = self.board[mv.to_sq as usize];
            self.remove(cur_piece, mv.to_sq);
            self.put(moved_piece, mv.to_sq);
        }

        self.move_piece(moved_piece, mv.to_sq, mv.from_sq);

        if let (Some(cap), Some(csq)) = (u.captured, u.captured_sq) {
            self.put(cap, csq);
        }

        self.recalc_occ();
    }

    pub fn find_move_uci(&self, uci: &str) -> Option<Move> {
        self.legal_moves()
            .into_iter()
            .find(|m| m.uci() == uci)
    }
}

impl Clone for Position {
    fn clone(&self) -> Self {
        self.clone_for_push()
    }
}

pub fn repetition_counts_along_uci_line(start_fen: &str, uci_moves: &[&str]) -> std::collections::HashMap<u64, u32> {
    let mut p = Position::from_fen(start_fen).unwrap_or_else(|_| Position::new());
    let mut counts = std::collections::HashMap::new();
    *counts.entry(p.key).or_insert(0) += 1;
    for uci in uci_moves {
        let Some(mv) = p.find_move_uci(uci) else {
            break;
        };
        p.push(mv);
        *counts.entry(p.key).or_insert(0) += 1;
    }
    counts
}

pub fn key_history_along_uci_line(start_fen: &str, uci_moves: &[&str]) -> Vec<u64> {
    let mut p = Position::from_fen(start_fen).unwrap_or_else(|_| Position::new());
    let mut keys = vec![p.key];
    for uci in uci_moves {
        let Some(mv) = p.find_move_uci(uci) else {
            break;
        };
        p.push(mv);
        keys.push(p.key);
    }
    keys
}
