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
  levels 7 and 8. This is why the whole app is GPL-3.0-or-later. Copyright (C) 2004-2026 the
  Stockfish developers; the contributors are listed in `engine/stockfish/AUTHORS` (copied unchanged
  from the same Stockfish source tree).
- Ported code: `engine/oppochess/src/engine/timeman.rs` is a Rust port of Stockfish's
  `src/timeman.cpp` (time management for clock games, GPL-3.0-or-later). It is compiled into
  `liboneboard_engine.so`, but the app's searches use a hard limit and never run it.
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

## Move sounds (T19)

`app/src/main/res/raw/sfx_move.ogg`, `sfx_capture.ogg`, `sfx_check.ogg`, `sfx_game_end.ogg`,
`sfx_puzzle_correct.ogg` and `sfx_puzzle_wrong.ogg` are own work for this project: short clicks and
tones synthesized from sine waves and noise with a Python script (numpy, written with libsndfile as
44.1 kHz mono Ogg Vorbis) on 2026-11-12. No third-party recording or sample is used. They are
dedicated to the public domain under CC0 1.0 Universal,
`https://creativecommons.org/publicdomain/zero/1.0/`.

## Online music: Jamendo and Radio Browser (T20)

- Songs come from the Jamendo API (`https://developer.jamendo.com`), used under Jamendo's API terms of
  use (`https://devportal.jamendo.com/api_terms_of_use`, read on 2026-11-12): non-commercial use; every
  song shows its artist, "Music from Jamendo", its Creative Commons licence link and a link to its
  Jamendo page; songs are streamed and never saved. The licence differs by song (for example
  CC BY-NC-ND 3.0); the link on Now Playing is the one Jamendo gives for that song.
- Radio stations come from the Radio Browser community database (`https://www.radio-browser.info`),
  used without a key and with the User-Agent `OneBoardChess/<version>`. The streams belong to their
  stations; the app only plays them.
- The Jamendo `client_id` is not in the repository: it is read from `local.properties` at build time.

## Libraries added in T20

| Library | Version | Licence |
|-|-|-|
| Retrofit and `converter-kotlinx-serialization` (Square) | 3.0.0 | Apache-2.0 |
| OkHttp (Square) | 5.5.1 | Apache-2.0 |
| kotlinx.serialization (JetBrains) | 1.9.0 | Apache-2.0 |
| Coil 3 (`coil-compose`, `coil-network-okhttp`) | 3.3.0 | Apache-2.0 |

Apache-2.0 is compatible with GPL-3.0 (one-way); T25 re-checks every dependency.
