use std::io::{self, BufRead, Write};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};
use std::thread::{self, JoinHandle};

use oppochess::engine::sf_nnue_bridge;
use oppochess::uci::{uci_string, UciEngine};

struct PonderHandle {
    stop: Arc<AtomicBool>,
    thread: Option<JoinHandle<()>>,
}

impl PonderHandle {
    fn new() -> Self {
        Self {
            stop: Arc::new(AtomicBool::new(false)),
            thread: None,
        }
    }

    fn stop(&mut self) {
        self.stop.store(true, Ordering::Release);
        if let Some(t) = self.thread.take() {
            let _ = t.join();
        }
        self.stop = Arc::new(AtomicBool::new(false));
    }
}

fn run_eval_cli(path: &str, fen: &str) -> i32 {
    match sf_nnue_bridge::Nnue::open(path) {
        Ok(n) => match n.eval_cp_white(fen) {
            Ok(cp) => {
                println!("eval (white cp): {cp}");
                0
            }
            Err(e) => {
                eprintln!("eval error: {e}");
                1
            }
        },
        Err(e) => {
            eprintln!("nnue init: {e}");
            eprintln!("net path: {path}");
            1
        }
    }
}

fn run_uci() -> i32 {
    let engine = Arc::new(Mutex::new(UciEngine::new(10)));
    let mut ponder = PonderHandle::new();
    let stdin = io::stdin();
    let mut stdout = io::stdout();

    loop {
        let mut line = String::new();
        if stdin.lock().read_line(&mut line).is_err() {
            break;
        }
        let line = line.trim();
        if line.is_empty() {
            continue;
        }
        let mut parts = line.split_whitespace();
        let cmd = parts.next().unwrap_or("");

        match cmd {
            "uci" => {
                let _ = writeln!(stdout, "id name oppochess 0.1");
                let _ = writeln!(stdout, "id author rustchess");
                let _ = writeln!(
                    stdout,
                    "option name Level type spin default 10 min 1 max 10"
                );
                let _ = writeln!(stdout, "option name GameId type string default \"\"");
                let _ = writeln!(
                    stdout,
                    "option name ThinkCapBulletMs type spin default 3000 min 0 max 600000"
                );
                let _ = writeln!(
                    stdout,
                    "option name ThinkCapBlitzMs type spin default 5000 min 0 max 600000"
                );
                let _ = writeln!(
                    stdout,
                    "option name ThinkCapRapidMs type spin default 15000 min 0 max 600000"
                );
                let _ = writeln!(
                    stdout,
                    "option name ThinkCapClassicalMs type spin default 30000 min 0 max 600000"
                );
                let _ = writeln!(
                    stdout,
                    "option name ThinkFloorMs type spin default 0 min 0 max 60000"
                );
                let _ = writeln!(
                    stdout,
                    "option name InitialTimeSec type spin default 300 min 1 max 86400"
                );
                let _ = writeln!(
                    stdout,
                    "option name IncrementSec type spin default 0 min 0 max 180"
                );
                let _ = writeln!(
                    stdout,
                    "option name LichessMoveOverheadMs type spin default 2000 min 0 max 60000"
                );
                let _ = writeln!(stdout, "uciok");
            }
            "isready" => {
                let _ = writeln!(stdout, "readyok");
            }
            "setoption" => {
                let mut name = String::new();
                let mut value = String::new();
                while let Some(p) = parts.next() {
                    if p == "name" {
                        name = parts.next().unwrap_or("").to_string();
                    } else if p == "value" {
                        value = parts.next().unwrap_or("").to_string();
                    }
                }
                let mut eng = engine.lock().unwrap();
                if name == "Level" {
                    if let Ok(lv) = value.parse::<u8>() {
                        eng.set_level(lv);
                    }
                } else if name == "GameId" {
                    eng.set_game_id(value);
                } else if name == "ThinkCapBulletMs" {
                    if let Ok(ms) = value.parse::<u64>() {
                        eng.set_think_cap_bullet_ms(ms);
                    }
                } else if name == "ThinkCapBlitzMs" {
                    if let Ok(ms) = value.parse::<u64>() {
                        eng.set_think_cap_blitz_ms(ms);
                    }
                } else if name == "ThinkCapRapidMs" {
                    if let Ok(ms) = value.parse::<u64>() {
                        eng.set_think_cap_rapid_ms(ms);
                    }
                } else if name == "ThinkCapClassicalMs" {
                    if let Ok(ms) = value.parse::<u64>() {
                        eng.set_think_cap_classical_ms(ms);
                    }
                } else if name == "ThinkFloorMs" {
                    if let Ok(ms) = value.parse::<u64>() {
                        eng.set_think_floor_ms(ms);
                    }
                } else if name == "InitialTimeSec" {
                    if let Ok(s) = value.parse::<i32>() {
                        eng.set_initial_time_s(s);
                    }
                } else if name == "IncrementSec" {
                    if let Ok(s) = value.parse::<i32>() {
                        eng.set_increment_s(s);
                    }
                } else if name == "LichessMoveOverheadMs" {
                    if let Ok(ms) = value.parse::<f64>() {
                        eng.set_lichess_move_overhead_ms(ms);
                    }
                }
            }
            "ucinewgame" => {
                ponder.stop();
                engine.lock().unwrap().new_game();
            }
            "position" => {
                ponder.stop();
                let kind = parts.next().unwrap_or("");
                let mut eng = engine.lock().unwrap();
                if kind == "startpos" {
                    let mut moves = Vec::new();
                    if parts.next() == Some("moves") {
                        moves.extend(parts);
                    }
                    eng.set_position_startpos(&moves);
                } else if kind == "fen" {
                    let mut fen_tokens: Vec<&str> = Vec::new();
                    let mut uci_moves: Vec<&str> = Vec::new();
                    while let Some(p) = parts.next() {
                        if p == "moves" {
                            uci_moves.extend(parts);
                            break;
                        }
                        fen_tokens.push(p);
                    }
                    let fen = fen_tokens.join(" ");
                    if eng.set_position_fen(&fen, &[]).is_ok() {
                        eng.apply_uci_moves(&uci_moves);
                    }
                }
            }
            "go" => {
                let go_args: Vec<&str> = parts.collect();
                let mut movetime_ms: Option<u64> = None;
                let mut depth: Option<i32> = None;
                let mut wtime_ms: Option<u64> = None;
                let mut btime_ms: Option<u64> = None;
                let mut winc_ms: Option<u64> = None;
                let mut binc_ms: Option<u64> = None;
                let mut movestogo: Option<u32> = None;
                let go_ponder = go_args.iter().any(|&p| p == "ponder");
                let mut i = 0usize;
                while i < go_args.len() {
                    match go_args[i] {
                        "depth" => {
                            if i + 1 < go_args.len() {
                                depth = go_args[i + 1].parse().ok();
                                i += 2;
                                continue;
                            }
                        }
                        "movetime" => {
                            if i + 1 < go_args.len() {
                                movetime_ms = go_args[i + 1].parse().ok();
                                i += 2;
                                continue;
                            }
                        }
                        "wtime" => {
                            if i + 1 < go_args.len() {
                                wtime_ms = go_args[i + 1].parse().ok();
                                i += 2;
                                continue;
                            }
                        }
                        "btime" => {
                            if i + 1 < go_args.len() {
                                btime_ms = go_args[i + 1].parse().ok();
                                i += 2;
                                continue;
                            }
                        }
                        "winc" => {
                            if i + 1 < go_args.len() {
                                winc_ms = go_args[i + 1].parse().ok();
                                i += 2;
                                continue;
                            }
                        }
                        "binc" => {
                            if i + 1 < go_args.len() {
                                binc_ms = go_args[i + 1].parse().ok();
                                i += 2;
                                continue;
                            }
                        }
                        "movestogo" => {
                            if i + 1 < go_args.len() {
                                movestogo = go_args[i + 1].parse().ok();
                                i += 2;
                                continue;
                            }
                        }
                        "nodes" => {
                            i += 2;
                            continue;
                        }
                        _ => {}
                    }
                    i += 1;
                }

                if go_ponder && movetime_ms.is_none() && depth.is_none() {
                    ponder.stop();
                    let budget_line = {
                        let mut eng = engine.lock().unwrap();
                        eng.clear_go_time();
                        if movetime_ms.is_some() || wtime_ms.is_some() || btime_ms.is_some() {
                            let st = eng.budget_from_go(
                                movetime_ms,
                                wtime_ms,
                                btime_ms,
                                winc_ms,
                                binc_ms,
                                movestogo,
                                true,
                            );
                            eng.set_go_search_time(st);
                            Some(format!(
                                "info string budget opt={:.2}s max={:.2}s stm={:.2}s ponder",
                                st.optimum_ms / 1000.0,
                                st.maximum_ms / 1000.0,
                                st.stm_clock_ms / 1000.0,
                            ))
                        } else {
                            None
                        }
                    };
                    if let Some(msg) = budget_line {
                        let _ = writeln!(stdout, "{msg}");
                    }
                    let stop = Arc::clone(&ponder.stop);
                    let eng = Arc::clone(&engine);
                    ponder.thread = Some(thread::spawn(move || {
                        let mut e = eng.lock().unwrap();
                        e.ponder_search(stop);
                    }));
                    let _ = stdout.flush();
                    continue;
                }

                ponder.stop();
                let (bestmove, info_lines) = {
                    let mut eng = engine.lock().unwrap();
                    eng.clear_go_time();
                    let mut info_lines: Vec<String> = Vec::new();
                    if movetime_ms.is_some() || wtime_ms.is_some() || btime_ms.is_some() {
                        let st = eng.budget_from_go(
                            movetime_ms,
                            wtime_ms,
                            btime_ms,
                            winc_ms,
                            binc_ms,
                            movestogo,
                            go_ponder,
                        );
                        eng.set_go_search_time(st);
                        info_lines.push(format!(
                            "info string budget opt={:.2}s max={:.2}s stm={:.2}s",
                            st.optimum_ms / 1000.0,
                            st.maximum_ms / 1000.0,
                            st.stm_clock_ms / 1000.0,
                        ));
                    } else if let Some(d) = depth {
                        eng.set_go_depth(d);
                    }
                    if let Some(info) = eng.last_info_string() {
                        let gid = eng.game_id();
                        if gid.is_empty() {
                            info_lines.push(format!("info string {info}"));
                        } else {
                            info_lines.push(format!("info string game={gid} {info}"));
                        }
                    }
                    let mv = eng.best_move();
                    (mv, info_lines)
                };
                for line in info_lines {
                    let _ = writeln!(stdout, "{line}");
                }
                if let Some(mv) = bestmove {
                    let _ = writeln!(stdout, "bestmove {}", uci_string(&mv));
                } else {
                    let _ = writeln!(stdout, "bestmove 0000");
                }
            }
            "stop" | "ponderhit" => {
                ponder.stop();
            }
            "quit" => {
                ponder.stop();
                break;
            }
            _ => {}
        }
        let _ = stdout.flush();
    }
    0
}

const USAGE: &str = "usage: oppochess [--net <big.nnue>]  |  oppochess eval --net <big.nnue> <fen>";

fn main() {
    let args: Vec<String> = std::env::args().collect();
    if args.len() >= 2 && args[1] == "eval" {
        if args.len() >= 5 && args[2] == "--net" {
            std::process::exit(run_eval_cli(&args[3], &args[4..].join(" ")));
        }
        eprintln!("{USAGE}");
        std::process::exit(2);
    }
    if args.len() >= 2 && args[1] == "--net" {
        let Some(path) = args.get(2) else {
            eprintln!("{USAGE}");
            std::process::exit(2);
        };
        if let Err(e) = sf_nnue_bridge::load_network(path) {
            eprintln!("nnue init: {e}");
            std::process::exit(1);
        }
    }
    std::process::exit(run_uci());
}
