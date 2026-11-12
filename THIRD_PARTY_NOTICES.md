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

## Included music (T18)

`app/src/main/assets/music/` holds three tracks that play with no permission and no network. The
list, with SHA-256 of each file, is `tracks.json`; the licence details are in `LICENSES.md` next to
it. The app shows the credits under "About and credits".

- *Dawn's Break* and *Snowdrops* by Shane Ivers (Silverman Sound), licensed under Creative Commons
  Attribution 4.0 International (CC BY 4.0), `https://creativecommons.org/licenses/by/4.0/`.
  Sources: `https://www.silvermansound.com/free-music/dawns-break` and
  `https://www.silvermansound.com/free-music/snowdrops`. Credit asked by the author:
  "Music: *Title* by Shane Ivers - https://www.silvermansound.com".
- *The Budding of Consciousness* by Yoiyami, released under CC0 1.0 Universal,
  `https://creativecommons.org/publicdomain/zero/1.0/`. Source: OpenGameArt,
  `https://opengameart.org/content/the-budding-of-consciousness-%E2%80%93-cc0-ambient-minimalist-theme-yoiyami-blue-series-%E2%80%93-no4`.
  No credit is required; the author suggests "Music by Yoiyami (CC0)".
- Changes: all three files were re-encoded to 128 kbps, 44.1 kHz MP3 (the originals were a
  320 kbps MP3 for the two Shane Ivers tracks and a 48 kHz WAV for Yoiyami's track). The music is
  not edited otherwise. The licence of each track was read on its source page on 2026-11-12.
