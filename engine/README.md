# engine/ — Rust workspace

| Crate | What it is |
|-|-|
| `oppochess` | The chess engine (copy of `rustchess`), library and desktop binary |
| `stockfish/` | Stockfish C++ sources and `Copying.txt` (GPL-3.0), used only by the `nnue` feature. Not a crate |
| `bridge` | `oneboard_engine`, the JNI library for Android (placeholder until T05) |
| `tools` | Developer tools such as `puzzle-check` (placeholder until T13) |

## Features of `oppochess`

All are off by default. The default build is pure Rust and compiles no C or C++.

| Feature | Adds | Where |
|-|-|-|
| `nnue` | Stockfish NNUE evaluation (C++ through `cc`) | phone (T26) and PC |
| `syzygy` | Syzygy tablebase probing (`shakmaty`, `shakmaty-syzygy`) | PC only |
| `expbook` | SQLite experience book and extra opening lines (`rusqlite`) | PC only |

Without `expbook` the opening book uses the embedded lines only. Without
`syzygy` and `expbook`, no data file is searched for (`chess_paths` is not built).

With `nnue` the network path is always passed in, never searched for. The small
network `nn-37f18f62d772.nnue` must sit in the same folder as the big one.

## Commands

```bash
cargo build --release                      # no features, no C/C++
cargo test                                 # fast, no C/C++
cargo build --release --features nnue
cargo test --features nnue
./target/release/oppochess eval --net <dir>/nn-c288c895ea92.nnue "<fen>"
./target/release/oppochess --net <dir>/nn-c288c895ea92.nnue   # UCI with NNUE
./target/release/oppochess                                     # UCI, classical
```

On Windows (MSVC), `nnue` builds `cpp/sf_nnue_bridge.cpp` into a DLL with MSYS2
g++ (`OPPOCHESS_GXX` to override its path) and loads it with `libloading`.

## Licence

Copyright (C) 2026 qm1719. The engine (`oppochess`, `bridge`, `tools`) is free software under the
GNU General Public License, version 3 or (at your option) any later version (GPL-3.0-or-later, full
text in `../LICENSE`). It comes WITHOUT ANY WARRANTY.

Engine source repository: TODO (link to follow).

Parts that come from Stockfish (Copyright (C) 2004-2026 the Stockfish developers, GPL-3.0-or-later;
contributors in `stockfish/AUTHORS`, licence text in `stockfish/Copying.txt`):

- `stockfish/src`: Stockfish C++ sources (the same tree as the original engine), compiled only with
  the `nnue` feature.
- `oppochess/src/engine/timeman.rs`: ported from Stockfish's `src/timeman.cpp`. Always compiled;
  the app's searches (hard limit) do not run it.

`shakmaty` and `shakmaty-syzygy` (`syzygy` feature, PC only) are GPL-3.0-or-later. Keep the notices
in `stockfish/` intact.
