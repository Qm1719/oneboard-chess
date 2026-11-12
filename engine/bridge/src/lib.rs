//! Native bridge `liboneboard_engine.so` (`api.md` §2, `architecture.md` §4.2).
//!
//! Stateless: every call carries the whole game as a start FEN plus the UCI moves, and gets
//! one UTF-8 text response back (`ok` or `err` on the first line, then `key=value` lines).
//! The logic lives in the plain functions below so the host can test it; `jni_glue` only
//! converts strings. Every entry point runs inside `catch_unwind` (`guarded`), so a Rust panic
//! becomes `err code=panic` instead of crossing JNI.
//!
//! With the `nnue` feature (T26, the phone build) `init_nnue_str` loads Stockfish's networks;
//! without it the bridge is pure Rust and `init_nnue_str` reports `nnue_not_built`. Either way,
//! levels 7–8 answer `nnue_missing` until a network is loaded.

use std::any::Any;
use std::collections::HashMap;
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::sync::atomic::{AtomicBool, AtomicI64, Ordering};
use std::sync::{Arc, Mutex, MutexGuard};
use std::time::Instant;

use oppochess::engine::agents_v4::SearchOutcome;
use oppochess::engine::levels::level_spec;
use oppochess::engine::position::WHITE;
use oppochess::engine::sf_nnue_bridge;
use oppochess::rules::{self, GameStatus, ReplayError};
use oppochess::{Move, Position};

mod jni_glue;

/// True when the bridge is built with the `nnue` feature.
const NNUE_BUILT: bool = cfg!(feature = "nnue");

/// Piece characters indexed by the engine's piece code (WP = 0 … BK = 11).
const PIECE_CHARS: &[u8; 12] = b"PNBRQKpnbrqk";

// ---------------------------------------------------------------------------------------------
// Responses

fn err(code: &str) -> String {
    format!("err\ncode={code}")
}

fn err_msg(code: &str, msg: &str) -> String {
    // A message must stay on one line.
    format!("err\ncode={code}\nmsg={}", msg.replace(['\n', '\r'], " "))
}

fn replay_err(e: ReplayError) -> String {
    match e {
        ReplayError::InvalidFen(f) => err_msg("bad_fen", &f.to_string()),
        ReplayError::IllegalMove { index } => format!("err\ncode=illegal_move\nindex={index}"),
    }
}

fn panic_message(payload: &(dyn Any + Send)) -> String {
    if let Some(s) = payload.downcast_ref::<&str>() {
        (*s).to_string()
    } else if let Some(s) = payload.downcast_ref::<String>() {
        s.clone()
    } else {
        "panic".to_string()
    }
}

/// Runs `f` and turns a panic into `err code=panic` (R-09, AC-29).
pub fn guarded<F: FnOnce() -> String>(f: F) -> String {
    catch_unwind(AssertUnwindSafe(f)).unwrap_or_else(|p| err_msg("panic", &panic_message(&*p)))
}

fn split_moves(moves_uci: &str) -> Vec<&str> {
    moves_uci.split_whitespace().collect()
}

fn status_str(s: GameStatus) -> &'static str {
    match s {
        GameStatus::Ongoing => "ongoing",
        GameStatus::Checkmate => "checkmate",
        GameStatus::Stalemate => "stalemate",
        GameStatus::DrawRepetition => "draw_repetition",
        GameStatus::DrawFiftyMove => "draw_fifty",
        GameStatus::DrawInsufficientMaterial => "draw_material",
    }
}

/// `x` capture (en passant included, as in FIDE notation), `c` castle, `e` en passant,
/// `p` promotion; `-` for none.
fn move_flags(pos: &Position, mv: Move) -> String {
    let mut f = String::new();
    if mv.is_ep || pos.board[mv.to_sq as usize] >= 0 {
        f.push('x');
    }
    if mv.is_castle {
        f.push('c');
    }
    if mv.is_ep {
        f.push('e');
    }
    if mv.promo.is_some() {
        f.push('p');
    }
    if f.is_empty() {
        f.push('-');
    }
    f
}

/// FEN with the en passant square only when an en passant capture is legal (`api.md` §2.1
/// example; same rule as `rules::repetition_key`, W-09). The engine's `to_fen` writes it after
/// every double push.
fn fen_str(pos: &Position, legal: &[Move]) -> String {
    let fen = pos.to_fen();
    if pos.ep_sq.is_none() || legal.iter().any(|m| m.is_ep) {
        return fen;
    }
    let mut fields: Vec<&str> = fen.split(' ').collect();
    if fields.len() == 6 {
        fields[3] = "-";
    }
    fields.join(" ")
}

fn board_str(pos: &Position) -> String {
    pos.board
        .iter()
        .map(|&p| if (0..12).contains(&p) { PIECE_CHARS[p as usize] as char } else { '.' })
        .collect()
}

// ---------------------------------------------------------------------------------------------
// Entry points (plain functions)

/// `engine=<version> nnue_built=0|1 nnue_loaded=0|1`.
pub fn version_str() -> String {
    format!(
        "engine={} nnue_built={} nnue_loaded={}",
        env!("CARGO_PKG_VERSION"),
        NNUE_BUILT as u8,
        sf_nnue_bridge::nnue_available() as u8
    )
}

/// The game after `moves_uci` from `start_fen` (`api.md` §2.1).
pub fn snapshot_str(start_fen: &str, moves_uci: &str) -> String {
    guarded(|| {
        let moves = split_moves(moves_uci);
        let r = match rules::replay(start_fen, &moves) {
            Ok(r) => r,
            Err(e) => return replay_err(e),
        };
        let pos = &r.pos;
        let status = rules::status(pos, &r.keys);
        let moves_now = pos.legal_moves();
        let legal: Vec<String> = if status == GameStatus::Ongoing {
            moves_now
                .iter()
                .map(|&mv| format!("{}:{}:{}", mv.uci(), rules::san(pos, mv), move_flags(pos, mv)))
                .collect()
        } else {
            Vec::new()
        };
        format!(
            "ok\nfen={}\nstm={}\ncheck={}\nstatus={}\nhalfmove={}\nboard={}\nlast={}\nsan={}\nlegal={}",
            fen_str(pos, &moves_now),
            if pos.side == WHITE { 'w' } else { 'b' },
            pos.in_check(None) as u8,
            status_str(status),
            pos.halfmove,
            board_str(pos),
            moves.last().copied().unwrap_or("-"),
            r.sans.join(" "),
            legal.join(" "),
        )
    })
}

/// The running search, if any: only one at a time (`err code=busy`).
struct Running {
    id: i64,
    cancel: Arc<AtomicBool>,
}

static RUNNING: Mutex<Option<Running>> = Mutex::new(None);
/// Id of the last `stop` that found no matching search, so a stop that arrives just before
/// its search starts still cancels it.
static STOPPED_EARLY: AtomicI64 = AtomicI64::new(i64::MIN);

fn running() -> MutexGuard<'static, Option<Running>> {
    RUNNING.lock().unwrap_or_else(|e| e.into_inner())
}

/// Clears `RUNNING` when the search ends, also when it panics.
struct RunningGuard;

impl Drop for RunningGuard {
    fn drop(&mut self) {
        *running() = None;
    }
}

/// Raw position keys along the game (oldest first, ending with the current one) and how often
/// each occurred, as `choose_move_cancellable` expects. The moves are already validated.
fn key_history(start_fen: &str, moves: &[&str]) -> (Vec<u64>, HashMap<u64, i32>) {
    let mut keys = Vec::with_capacity(moves.len() + 1);
    if let Ok(mut pos) = rules::parse_fen_strict(start_fen) {
        keys.push(pos.key);
        for uci in moves {
            let Some(mv) = pos.find_move_uci(uci) else { break };
            pos.push(mv);
            keys.push(pos.key);
        }
    }
    let mut rep = HashMap::new();
    for &k in &keys {
        *rep.entry(k).or_insert(0) += 1;
    }
    (keys, rep)
}

/// Engine move at `level` (1–8, `api.md` §2.3). Blocking; `stop(search_id)` cancels it.
pub fn best_move_str(start_fen: &str, moves_uci: &str, level: i32, search_id: i64) -> String {
    guarded(|| {
        let Some(spec) = u8::try_from(level).ok().and_then(level_spec) else {
            return err_msg("bad_level", &format!("level {level} is outside 1..8"));
        };
        let moves = split_moves(moves_uci);
        let r = match rules::replay(start_fen, &moves) {
            Ok(r) => r,
            Err(e) => return replay_err(e),
        };
        if rules::status(&r.pos, &r.keys) != GameStatus::Ongoing {
            return err("no_move");
        }

        let cancel = Arc::new(AtomicBool::new(false));
        {
            let mut slot = running();
            if slot.is_some() {
                return err("busy");
            }
            *slot = Some(Running { id: search_id, cancel: Arc::clone(&cancel) });
        }
        let _guard = RunningGuard;
        if STOPPED_EARLY.load(Ordering::SeqCst) == search_id {
            cancel.store(true, Ordering::SeqCst);
        }

        let (keys, rep) = key_history(start_fen, &moves);
        let mut agent = spec.new_agent(None);
        let start = Instant::now();
        match spec.search(agent.as_mut(), &r.pos, &rep, &keys, cancel) {
            SearchOutcome::Move(mv, depth, nodes) => format!(
                "ok\nmove={}\ndepth={depth}\nnodes={nodes}\nms={}",
                mv.uci(),
                start.elapsed().as_millis()
            ),
            SearchOutcome::Cancelled => err("cancelled"),
            SearchOutcome::NoMove => err("no_move"),
            SearchOutcome::NnueMissing => err("nnue_missing"),
        }
    })
}

/// Cancels the search with this id; does nothing for an id that already finished.
pub fn stop(search_id: i64) {
    let _ = catch_unwind(|| {
        let slot = running();
        match slot.as_ref() {
            Some(r) if r.id == search_id => r.cancel.store(true, Ordering::SeqCst),
            _ => STOPPED_EARLY.store(search_id, Ordering::SeqCst),
        }
    });
}

/// Leaf count of the legal move tree; `-1` on a bad FEN, a negative depth or a panic.
pub fn perft(fen: &str, depth: i32) -> i64 {
    catch_unwind(|| {
        let Ok(depth) = u32::try_from(depth) else { return -1 };
        match rules::parse_fen_strict(fen) {
            Ok(mut pos) => i64::try_from(rules::perft(&mut pos, depth)).unwrap_or(-1),
            Err(_) => -1,
        }
    })
    .unwrap_or(-1)
}

/// Loads the NNUE networks: `big_net_path` is the big network; the small one must sit in the
/// same directory (`api.md` §2). `ok`, or `err code=nnue_load` (missing, damaged or unreadable
/// file) or `code=nnue_not_built`. Loading twice is a no-op that answers `ok`.
pub fn init_nnue_str(big_net_path: &str) -> String {
    guarded(|| {
        if !NNUE_BUILT {
            return err_msg("nnue_not_built", "bridge built without the nnue feature");
        }
        match sf_nnue_bridge::load_network(big_net_path) {
            Ok(()) => "ok".to_string(),
            Err(e) => err_msg("nnue_load", &e),
        }
    })
}
