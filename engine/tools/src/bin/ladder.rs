//! `ladder`: plays level N against level N−1 to check AC-36 and times every engine move (T22).
//!
//! Usage:
//!   ladder --levels <high>,<low> [--games 40] [--first 0] [--opening-plies 4] [--max-plies 300]
//!          [--nnue <path to the big .nnue file>] [--seed 1]
//!
//! Each move goes through `levels::level_spec(n).search(..)` with a fresh agent, as the bridge does
//! (`best_move_str`), so the depth caps, second-best chance, opening book and hard limits are the
//! app's. Games are numbered from `--first`; game `g` uses opening `g / 2` and the higher level has
//! White when `g` is even, so each opening is played once with each colour. An opening is
//! `--opening-plies` random legal half-moves from the start position (seeded, the same for every
//! level pair); without it, levels with no randomness would replay the same two games 20 times.
//! A game still running after `--max-plies` half-moves is scored as a draw (`max_plies`).
//!
//! Output, one line per game:
//!   `game=<g> white=<lvl> black=<lvl> result=1-0|0-1|1/2 reason=<..> plies=<n> high_score=<1|0.5|0>`
//! then one line per level: `time level=<n> moves=<n> mean_ms=<..> p95_ms=<..> max_ms=<..>
//! limit_ms=<..> over_limit=<n>`, and a summary `summary high=<n> low=<n> games=<n> score=<..>
//! pct=<..>`. Run several processes with different `--first` to use more cores: the NNUE
//! evaluation sits behind one lock, so threads would not help.
//!
//! Levels 7–8 need `--nnue` and a build with `--features oppochess/nnue`; without a loaded
//! network they stop with an error, never falling back to the classical evaluation.

use std::collections::HashMap;
use std::process::ExitCode;
use std::sync::atomic::AtomicBool;
use std::sync::Arc;
use std::time::Instant;

use oppochess::engine::agents_v4::SearchOutcome;
use oppochess::engine::levels::{level_spec, LevelSpec};
use oppochess::engine::sf_nnue_bridge;
use oppochess::rules::{self, GameStatus};
use oppochess::{Position, START_FEN};

struct Args {
    high: u8,
    low: u8,
    games: u32,
    first: u32,
    opening_plies: u32,
    max_plies: u32,
    nnue: Option<String>,
    seed: u64,
}

fn parse_args() -> Result<Args, String> {
    let mut a = Args {
        high: 0,
        low: 0,
        games: 40,
        first: 0,
        opening_plies: 4,
        max_plies: 300,
        nnue: None,
        seed: 1,
    };
    let mut it = std::env::args().skip(1);
    while let Some(flag) = it.next() {
        let mut value = || it.next().ok_or_else(|| format!("{flag} needs a value"));
        match flag.as_str() {
            "--levels" => {
                let v = value()?;
                let (h, l) = v.split_once(',').ok_or("--levels is <high>,<low>")?;
                a.high = h.parse().map_err(|_| "bad level")?;
                a.low = l.parse().map_err(|_| "bad level")?;
            }
            "--games" => a.games = value()?.parse().map_err(|_| "bad --games")?,
            "--first" => a.first = value()?.parse().map_err(|_| "bad --first")?,
            "--opening-plies" => a.opening_plies = value()?.parse().map_err(|_| "bad --opening-plies")?,
            "--max-plies" => a.max_plies = value()?.parse().map_err(|_| "bad --max-plies")?,
            "--nnue" => a.nnue = Some(value()?),
            "--seed" => a.seed = value()?.parse().map_err(|_| "bad --seed")?,
            other => return Err(format!("unknown argument {other}")),
        }
    }
    if level_spec(a.high).is_none() || level_spec(a.low).is_none() {
        return Err("--levels needs two levels in 1..8".into());
    }
    Ok(a)
}

/// SplitMix64: a small seeded generator, so the openings need no extra dependency.
struct SplitMix(u64);

impl SplitMix {
    fn next(&mut self) -> u64 {
        self.0 = self.0.wrapping_add(0x9E37_79B9_7F4A_7C15);
        let mut z = self.0;
        z = (z ^ (z >> 30)).wrapping_mul(0xBF58_476D_1CE4_E5B9);
        z = (z ^ (z >> 27)).wrapping_mul(0x94D0_49BB_1331_11EB);
        z ^ (z >> 31)
    }
}

/// The game so far: position, raw keys for the search and repetition keys for `rules::status`.
struct Game {
    pos: Position,
    keys: Vec<u64>,
    rep_keys: Vec<u64>,
    plies: u32,
}

impl Game {
    fn new() -> Self {
        let pos = rules::parse_fen_strict(START_FEN).expect("start FEN");
        Game { keys: vec![pos.key], rep_keys: vec![rules::repetition_key(&pos)], pos, plies: 0 }
    }

    fn status(&self) -> GameStatus {
        rules::status(&self.pos, &self.rep_keys)
    }

    fn play(&mut self, mv: oppochess::Move) {
        self.pos.push(mv);
        self.keys.push(self.pos.key);
        self.rep_keys.push(rules::repetition_key(&self.pos));
        self.plies += 1;
    }
}

/// Opening `index`: random legal half-moves that leave the game ongoing.
fn opening(seed: u64, index: u32, plies: u32) -> Game {
    let mut rng = SplitMix(seed ^ (u64::from(index) + 1).wrapping_mul(0x2545_F491_4F6C_DD1D));
    loop {
        let mut g = Game::new();
        while g.plies < plies && g.status() == GameStatus::Ongoing {
            let legal = g.pos.legal_moves();
            let mv = legal[(rng.next() % legal.len() as u64) as usize];
            g.play(mv);
        }
        if g.status() == GameStatus::Ongoing {
            return g;
        }
    }
}

#[derive(Default)]
struct Times(Vec<u64>);

impl Times {
    fn line(&self, spec: &LevelSpec) -> String {
        let mut v = self.0.clone();
        v.sort_unstable();
        let n = v.len();
        let mean = if n == 0 { 0.0 } else { v.iter().sum::<u64>() as f64 / n as f64 };
        let p95 = if n == 0 { 0 } else { v[((n * 95).div_ceil(100)).saturating_sub(1)] };
        let max = v.last().copied().unwrap_or(0);
        let over = v.iter().filter(|&&t| t > spec.hard_limit_ms).count();
        format!(
            "time level={} moves={n} mean_ms={mean:.1} p95_ms={p95} max_ms={max} limit_ms={} over_limit={over}",
            spec.level, spec.hard_limit_ms
        )
    }
}

/// One engine move at `spec`, timed; the same calls as the bridge's `best_move_str`.
fn engine_move(spec: &LevelSpec, g: &Game, seed: u64) -> Result<(oppochess::Move, u64), String> {
    let mut rep = HashMap::new();
    for &k in &g.keys {
        *rep.entry(k).or_insert(0) += 1;
    }
    let mut agent = spec.new_agent(Some(seed));
    let start = Instant::now();
    let outcome = spec.search(agent.as_mut(), &g.pos, &rep, &g.keys, Arc::new(AtomicBool::new(false)));
    let ms = start.elapsed().as_millis() as u64;
    match outcome {
        SearchOutcome::Move(mv, _, _) => Ok((mv, ms)),
        SearchOutcome::NnueMissing => Err(format!("level {} needs NNUE: pass --nnue and build with --features oppochess/nnue", spec.level)),
        SearchOutcome::NoMove => Err("search returned no move in an ongoing position".into()),
        SearchOutcome::Cancelled => Err("search cancelled".into()),
    }
}

fn reason(s: GameStatus) -> &'static str {
    match s {
        GameStatus::Ongoing => "max_plies",
        GameStatus::Checkmate => "checkmate",
        GameStatus::Stalemate => "stalemate",
        GameStatus::DrawRepetition => "repetition",
        GameStatus::DrawFiftyMove => "fifty_move",
        GameStatus::DrawInsufficientMaterial => "insufficient_material",
    }
}

fn run(a: &Args) -> Result<(), String> {
    if let Some(path) = &a.nnue {
        sf_nnue_bridge::load_network(path)?;
    }
    let high = level_spec(a.high).unwrap();
    let low = level_spec(a.low).unwrap();
    let mut times: HashMap<u8, Times> = HashMap::new();
    let mut score = 0.0;
    let mut move_seed = SplitMix(a.seed.wrapping_add(u64::from(a.first)));

    for gi in a.first..a.first + a.games {
        let high_white = gi % 2 == 0;
        let (white, black) = if high_white { (high, low) } else { (low, high) };
        let mut g = opening(a.seed, gi / 2, a.opening_plies);
        while g.status() == GameStatus::Ongoing && g.plies < a.max_plies {
            let spec = if g.pos.side == oppochess::engine::position::WHITE { white } else { black };
            let (mv, ms) = engine_move(spec, &g, move_seed.next())?;
            times.entry(spec.level).or_default().0.push(ms);
            g.play(mv);
        }
        let status = g.status();
        // The side to move is mated.
        let (result, white_score) = match status {
            GameStatus::Checkmate if g.pos.side == oppochess::engine::position::WHITE => ("0-1", 0.0),
            GameStatus::Checkmate => ("1-0", 1.0),
            _ => ("1/2", 0.5),
        };
        let high_score = if high_white { white_score } else { 1.0 - white_score };
        score += high_score;
        println!(
            "game={gi} white={} black={} result={result} reason={} plies={} high_score={high_score}",
            white.level,
            black.level,
            reason(status),
            g.plies
        );
    }
    for spec in [high, low] {
        if let Some(t) = times.get(&spec.level) {
            println!("{}", t.line(spec));
        }
    }
    println!(
        "summary high={} low={} games={} score={score} pct={:.1}",
        high.level,
        low.level,
        a.games,
        100.0 * score / f64::from(a.games.max(1))
    );
    Ok(())
}

fn main() -> ExitCode {
    let args = match parse_args() {
        Ok(a) => a,
        Err(e) => {
            eprintln!("error: {e}");
            return ExitCode::from(2);
        }
    };
    match run(&args) {
        Ok(()) => ExitCode::SUCCESS,
        Err(e) => {
            eprintln!("error: {e}");
            ExitCode::FAILURE
        }
    }
}
