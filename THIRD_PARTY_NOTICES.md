# Third-party notices — OneBoard Chess

The app is GPL-3.0-or-later (see `LICENSE`). This file lists third-party material and its licence.
T25 completes it (libraries, Stockfish and network files, puzzles, music, sounds).

## Chess piece symbols (T09)

The pieces on the board are the Unicode characters U+265A–U+265F (black king … black pawn) drawn
with the text font of the device, followed by U+FE0E to force the text form. The app bundles no
piece image and no font, so no third-party piece artwork or font file ships in the APK. The glyph
style is the one used by the earlier engine's GUI (`submission v5/engine/gui.py`). How the symbols
look depends on the font the device provides (Noto Sans Symbols on Android).

## Lichess puzzle database (T13)

`app/src/main/assets/puzzles/puzzles_v1.csv` is a subset of 3,996 rows of the Lichess puzzle
database (`https://database.lichess.org/lichess_db_puzzle.csv.zst`, file of 2026-11-01), released
by lichess.org under Creative Commons CC0 1.0. Columns and lines are unchanged except that the
`DailyDate` column is dropped. How the subset is built: `tools/puzzles/README.md`.

## Stockfish NNUE code and networks (T26)

- Code: `engine/stockfish/src` (Stockfish, GPL-3.0; licence text in `engine/stockfish/Copying.txt`)
  is compiled into `liboneboard_engine.so` with the `nnue` feature. It evaluates positions at
  levels 7 and 8. This is why the whole app is GPL-3.0-or-later.
- Networks: `app/src/main/assets/nnue/` holds Stockfish's two default networks, unchanged:
  `nn-c288c895ea92.nnue` (108,919,594 bytes, stored gzipped as `nn-c288c895ea92.nnue.gz` because
  GitHub refuses files over 100 MB) and `nn-37f18f62d772.nnue` (3,519,630 bytes). The SHA-256 of
  each file is in `nnue.json`, and its first 12 hex digits are the file name, as Stockfish names
  its networks. Source: the Stockfish test server (`https://tests.stockfishchess.org/api/nn/<name>`),
  archived at `https://github.com/official-stockfish/networks`.
- Network licence: Debian's packaging of Stockfish 17 records the networks from
  `official-stockfish/networks` as CC0 (`https://sources.debian.org/src/stockfish/17-1/debian/copyright`).
  CC0 and GPL-3.0 are both compatible with this GPL-3.0-or-later app, so shipping is allowed either
  way. T25 confirms this against the networks repository itself.
