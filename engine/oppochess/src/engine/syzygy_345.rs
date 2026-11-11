//! Syzygy probing for the bundled 3–4–5 piece set (mirrors engine/syzygy_345.py).

use std::fs;
use std::path::{Path, PathBuf};
use std::sync::{Mutex, OnceLock};

use shakmaty::fen::Fen;
use shakmaty::uci::UciMove;
use shakmaty::{CastlingMode, Chess, Color, Move, Position, Role};
use shakmaty_syzygy::{Tablebase, Wdl};

use crate::engine::chess_paths;

type Tb = Tablebase<Chess>;

fn dir_has_syzygy_files(path: &Path) -> bool {
    let Ok(rd) = fs::read_dir(path) else {
        return false;
    };
    for ent in rd.flatten() {
        let name = ent.file_name().to_string_lossy().to_ascii_lowercase();
        if name.ends_with(".rtbw") || name.ends_with(".rtbz") {
            return true;
        }
    }
    false
}

fn find_syzygy_leaf_dir(root: &Path) -> Option<PathBuf> {
    if dir_has_syzygy_files(root) {
        return Some(root.to_path_buf());
    }
    let Ok(rd) = fs::read_dir(root) else {
        return None;
    };
    for ent in rd.flatten() {
        let p = ent.path();
        if p.is_dir() && dir_has_syzygy_files(&p) {
            return Some(p);
        }
    }
    None
}

fn candidate_tb_roots() -> Vec<PathBuf> {
    let mut out = Vec::new();
    for root in chess_paths::chess_root_candidates() {
        out.push(root.join("data/syzygy"));
        out.push(root.join("data/3-4-5_pieces_Syzygy/3-4-5"));
    }
    out
}

pub fn find_syzygy_path() -> Option<PathBuf> {
    for key in ["SYZYGY_PATH", "SYZYGY"] {
        if let Ok(v) = std::env::var(key) {
            let t = v.trim();
            if !t.is_empty() {
                if let Some(leaf) = find_syzygy_leaf_dir(Path::new(t)) {
                    return Some(leaf);
                }
            }
        }
    }
    for path in candidate_tb_roots() {
        if let Some(leaf) = find_syzygy_leaf_dir(&path) {
            return Some(leaf);
        }
    }
    None
}

pub fn max_syzygy_pieces() -> usize {
    std::env::var("SYZYGY_MAX_PIECES")
        .ok()
        .and_then(|v| v.trim().parse().ok())
        .map(|n: usize| n.clamp(3, 7))
        .unwrap_or(5)
}

struct TbState {
    path: Option<PathBuf>,
    tables: Tb,
}

impl TbState {
    fn new() -> Self {
        Self {
            path: None,
            tables: Tablebase::new(),
        }
    }

    fn ensure(&mut self) -> Option<&Tb> {
        let path = find_syzygy_path()?;
        if self.path.as_ref() != Some(&path) {
            self.tables = Tablebase::new();
            if self.tables.add_directory(&path).is_err() {
                self.path = None;
                return None;
            }
            self.path = Some(path);
        }
        Some(&self.tables)
    }
}

fn tb_state() -> &'static Mutex<TbState> {
    static TB: OnceLock<Mutex<TbState>> = OnceLock::new();
    TB.get_or_init(|| Mutex::new(TbState::new()))
}

fn with_tables<F, T>(f: F) -> Option<T>
where
    F: FnOnce(&Tb) -> Option<T>,
{
    let mut g = tb_state().lock().ok()?;
    let tb = g.ensure()?;
    f(tb)
}

fn wdl_to_i32(w: Wdl) -> i32 {
    match w {
        Wdl::Loss => -2,
        Wdl::BlessedLoss => -1,
        Wdl::Draw => 0,
        Wdl::CursedWin => 1,
        Wdl::Win => 2,
    }
}

fn fen_to_chess(fen: &str) -> Option<Chess> {
    let fen: Fen = fen.parse().ok()?;
    let pos: Chess = fen.into_position(CastlingMode::Standard).ok()?;
    if !pos.castles().is_empty() {
        return None;
    }
    Some(pos)
}

fn piece_count(pos: &Chess) -> usize {
    pos.board().occupied().count()
}

fn tiebreak_tuple(board: &Chess, mv: Move) -> (i32, i32, String) {
    let uci = move_to_uci(mv);

    if let Some(promo) = mv.promotion() {
        let promo_rank = match promo {
            Role::Queen => 0,
            Role::Rook => 1,
            Role::Bishop | Role::Knight => 2,
            _ => 3,
        };
        return (0, promo_rank, uci);
    }

    if mv.role() == Role::Pawn && mv.capture().is_none() {
        if let Some(from) = mv.from() {
            let fr = from.rank();
            let tr = mv.to().rank();
            let adv = if board.turn() == Color::White {
                i32::from(tr) - i32::from(fr)
            } else {
                i32::from(fr) - i32::from(tr)
            };
            if adv > 0 {
                return (1, -adv, uci);
            }
            return (2, 0, uci);
        }
    }

    if let Ok(after) = board.clone().play(mv) {
        if after.is_check() {
            return (3, 0, uci);
        }
    }

    match mv.role() {
        Role::Queen => (4, 0, uci),
        Role::Bishop | Role::Knight => (5, 0, uci),
        Role::Rook => (6, 0, uci),
        Role::King => (7, 0, uci),
        Role::Pawn => (8, 0, uci),
    }
}

fn move_to_uci(mv: Move) -> String {
    UciMove::from_standard(mv).to_string()
}

fn probe_move_wdl_dtz(tb: &Tb, board: &Chess, mv: Move) -> Option<(i32, i32)> {
    let after = board.clone().play(mv).ok()?;
    let wdl_cur = -wdl_to_i32(tb.probe_wdl(&after).ok()?.after_zeroing());
    let dtz_raw = tb
        .probe_dtz(&after)
        .ok()
        .map(|m| m.ignore_rounding().0)?;
    let dtz_cur = -dtz_raw;
    Some((wdl_cur, dtz_cur))
}

fn dtz_key(w: i32, dtz_cur: i32) -> i32 {
    if w > 0 {
        -dtz_cur
    } else if w < 0 {
        dtz_cur
    } else {
        0
    }
}

pub fn probe_bestmove(fen: &str) -> Option<String> {
    let board = fen_to_chess(fen)?;
    let n = piece_count(&board);
    if n > max_syzygy_pieces() {
        return None;
    }

    with_tables(|tb| {
        let mut best: Option<Move> = None;
        let mut best_wdl: Option<i32> = None;
        let mut best_dtz_key: Option<i32> = None;

        for mv in board.legal_moves() {
            let (w, dtz_cur) = match probe_move_wdl_dtz(tb, &board, mv) {
                Some(v) => v,
                None => return None,
            };
            let dtz_k = dtz_key(w, dtz_cur);

            if best_wdl.is_none_or(|bw| w > bw) {
                best_wdl = Some(w);
                best_dtz_key = Some(dtz_k);
                best = Some(mv);
            } else if best_wdl == Some(w) {
                if let (Some(bm), Some(bdk)) = (best.as_ref(), best_dtz_key) {
                    if w != 0 && bdk != dtz_k {
                        if dtz_k > bdk {
                            best_dtz_key = Some(dtz_k);
                            best = Some(mv);
                        }
                    } else if tiebreak_tuple(&board, mv) < tiebreak_tuple(&board, *bm) {
                        best = Some(mv);
                    }
                }
            }
        }
        best.map(move_to_uci)
    })
}

pub fn probe_bestmoves(fen: &str) -> Option<Vec<String>> {
    let board = fen_to_chess(fen)?;
    let n = piece_count(&board);
    if n > max_syzygy_pieces() {
        return None;
    }

    with_tables(|tb| {
        let mut best_wdl: Option<i32> = None;
        let mut best_moves: Vec<Move> = Vec::new();
        let mut best_dtz_key: Option<i32> = None;

        for mv in board.legal_moves() {
            let (w, dtz_cur) = match probe_move_wdl_dtz(tb, &board, mv) {
                Some(v) => v,
                None => return None,
            };
            let dtz_k = dtz_key(w, dtz_cur);

            if best_wdl.is_none_or(|bw| w > bw) {
                best_wdl = Some(w);
                best_dtz_key = Some(dtz_k);
                best_moves = vec![mv];
            } else if best_wdl == Some(w) {
                if w != 0 && best_dtz_key.is_some() && dtz_k != best_dtz_key.unwrap() {
                    if dtz_k > best_dtz_key.unwrap() {
                        best_dtz_key = Some(dtz_k);
                        best_moves = vec![mv];
                    }
                } else {
                    best_moves.push(mv);
                }
            }
        }

        let mut out: Vec<String> = best_moves.into_iter().map(move_to_uci).collect();
        out.sort();
        out.dedup();
        if out.is_empty() { None } else { Some(out) }
    })
}

pub struct SyzygyInfo {
    pub path: PathBuf,
    pub pieces: usize,
    pub wdl: i32,
    pub bestmove: Option<String>,
    pub best_wdl: i32,
    pub best_dtz: i32,
}

pub fn probe_info(fen: &str) -> Option<SyzygyInfo> {
    let board = fen_to_chess(fen)?;
    let n = piece_count(&board);
    if n > max_syzygy_pieces() {
        return None;
    }

    with_tables(|tb| {
        let path = find_syzygy_path()?;
        let wdl = wdl_to_i32(tb.probe_wdl(&board).ok()?.after_zeroing());

        let mut best: Option<Move> = None;
        let mut best_wdl: Option<i32> = None;
        let mut best_dtz = 0i32;
        let mut best_dtz_key: Option<i32> = None;

        for mv in board.legal_moves() {
            let (w, dtz_cur) = match probe_move_wdl_dtz(tb, &board, mv) {
                Some(v) => v,
                None => return None,
            };
            let dtz_k = dtz_key(w, dtz_cur);

            if best_wdl.is_none_or(|bw| w > bw) {
                best = Some(mv);
                best_wdl = Some(w);
                best_dtz = dtz_cur;
                best_dtz_key = Some(dtz_k);
            } else if best_wdl == Some(w) {
                if let (Some(bm), Some(bdk)) = (best.as_ref(), best_dtz_key) {
                    if w != 0 && bdk != dtz_k {
                        if dtz_k > bdk {
                            best = Some(mv);
                            best_wdl = Some(w);
                            best_dtz = dtz_cur;
                            best_dtz_key = Some(dtz_k);
                        }
                    } else if tiebreak_tuple(&board, mv) < tiebreak_tuple(&board, *bm) {
                        best = Some(mv);
                        best_wdl = Some(w);
                        best_dtz = dtz_cur;
                    }
                }
            }
        }

        Some(SyzygyInfo {
            path,
            pieces: n,
            wdl,
            bestmove: best.map(move_to_uci),
            best_wdl: best_wdl.unwrap_or(0),
            best_dtz,
        })
    })
}

/// Drop cached tablebase handles (e.g. after changing `SYZYGY_PATH`).
pub fn reload_tablebases() {
    if let Ok(mut g) = tb_state().lock() {
        *g = TbState::new();
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn tb_available() -> bool {
        find_syzygy_path().is_some()
    }

    /// Regression: lichess t3OZXZMn ply 129 — Rg6+ must not be TB-best (worse DTZ than g7g5/g7h7).
    #[test]
    fn t3ozxzmn_rg6_not_best() {
        if !tb_available() {
            eprintln!("skip: no syzygy tables");
            return;
        }
        let fen = "8/6R1/3k4/7p/7P/3K4/8/8 w - - 1 65";
        let cands = probe_bestmoves(fen).expect("probe_bestmoves");
        assert!(
            !cands.iter().any(|m| m == "g7g6"),
            "Rg6+ has worse DTZ than conversion rook moves, got {cands:?}"
        );
        assert!(
            cands.iter().any(|m| m == "g7g5") && cands.iter().any(|m| m == "g7h7"),
            "expected g7g5 and g7h7 among best, got {cands:?}"
        );
        let bm = probe_bestmove(fen).expect("probe_bestmove");
        assert_ne!(bm, "g7g6");
        assert!(bm == "g7g5" || bm == "g7h7", "got {bm}");
    }

    /// Regression: lichess aEtntPUr move 97 — Rh8 must not be in TB best moves.
    #[test]
    fn move97_rh8_excluded_from_bestmoves() {
        if !tb_available() {
            eprintln!("skip: no syzygy tables");
            return;
        }
        let fen = "2r5/8/8/8/8/3n1k2/8/1K5R w - - 8 97";
        let cands = probe_bestmoves(fen).expect("probe_bestmoves");
        assert!(
            !cands.iter().any(|m| m == "h1h8"),
            "Rh8 must be losing, got {cands:?}"
        );
        assert!(
            cands.len() >= 11,
            "expected 11 drawing moves, got {}: {cands:?}",
            cands.len()
        );
        for uci in &cands {
            assert!(
                !uci.contains('-'),
                "candidates must be plain UCI, got {uci:?}"
            );
        }
        let bm = probe_bestmove(fen).expect("probe_bestmove");
        assert_ne!(bm, "h1h8");
        assert!(!bm.contains('-'));
    }
}
