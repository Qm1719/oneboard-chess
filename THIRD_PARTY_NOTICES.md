# Third-party notices — OneBoard Chess

The app is GPL-3.0-or-later (see `LICENSE`). This file lists every third-party item that is in the
repository or in the APK, with its licence: the chess symbols, the puzzle data, Stockfish and its
networks, the music, the sounds, the online services and every library. It was completed and
checked in T25 on 2026-11-12; the size of each part is in `docs/test/size-report.md`.

## Chess piece symbols (T09)

The pieces on the board are the Unicode characters U+265A–U+265F (black king … black pawn) drawn
with the text font of the device, followed by U+FE0E to force the text form. The app bundles no
piece image and no font, so no third-party piece artwork or font file ships in the APK. The glyph
style is the one used by the earlier engine's GUI (`submission v5/engine/gui.py`). How the symbols
look depends on the font the device provides (Noto Sans Symbols on Android).

## Material Symbols icons

The app's icons (play, pause, next, previous, music note, shuffle, repeat, repeat one, more, back,
error, info, check) are Google's Material Symbols, style Rounded, weight 400, 24 px. Their SVG path data is
copied unchanged from https://github.com/google/material-design-icons (`symbols/web/`) into
`app/src/main/java/com/phubv/oneboard/ui/common/MaterialSymbols.kt`; no icon library is added.

- Licence: Apache License 2.0, https://www.apache.org/licenses/LICENSE-2.0
- Copyright: Google LLC

The launcher icon (`res/drawable/ic_launcher.xml`) is own work and the chess pieces are the Unicode
symbols described above.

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
- Network licence: CC0 1.0. Checked in T25 on the networks repository itself
  (`https://github.com/official-stockfish/networks`): its README says "All networks in this
  repository were uploaded by the authors under the CC0 license" and the repository has a
  `LICENSE` file shown as CC0-1.0. Debian's packaging of Stockfish 17 records the same
  (`https://sources.debian.org/src/stockfish/17-1/debian/copyright`). CC0 is compatible with this
  GPL-3.0-or-later app. The two files are the default networks of the Stockfish source tree in
  `engine/stockfish/`, not retrained or edited.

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

## Libraries in the APK (T25)

The licence of every artifact on the release runtime classpath was read from its published POM
(`./gradlew :app:dependencies --configuration releaseRuntimeClasspath`): 187 resolved artifacts.
184 declare Apache-2.0 in their POM. The other three (`guava`, `failureaccess`,
`listenablefuture`, all from Guava) declare no licence in their own POM; Guava is Apache-2.0
(`https://github.com/google/guava/blob/master/LICENSE`), so **all 187 are Apache-2.0**.
Apache-2.0 is compatible with GPL-3.0-or-later (one way: the combined app is GPL-3.0-or-later).
The versions below are the ones in `gradle/libs.versions.toml`.

| Library (direct dependency) | Version | Licence | Used for |
|-|-|-|-|
| AndroidX Core KTX, Lifecycle Runtime KTX, Activity Compose, Navigation Compose | 1.19.1, 2.11.0, 1.13.0, 2.10.2 | Apache-2.0 | App shell, navigation |
| Jetpack Compose (BOM 2026.09.00: `ui`, `ui-graphics`, `ui-tooling-preview`, Material 3) | BOM 2026.09.00 | Apache-2.0 | UI |
| Hilt (`hilt-android`) and `hilt-navigation-compose` (Google, AndroidX) | 2.60.1, 1.4.0 | Apache-2.0 | Dependency injection |
| Room (`room-runtime`) | 2.8.5 | Apache-2.0 | Local database |
| Media3 (`media3-exoplayer`, `media3-session`) | 1.11.1 | Apache-2.0 | Music playback and notification |
| Retrofit and `converter-kotlinx-serialization` (Square) | 3.0.0 | Apache-2.0 | Online music requests |
| OkHttp (Square) | 5.5.1 | Apache-2.0 | HTTP client |
| kotlinx.serialization JSON (JetBrains) | 1.9.0 | Apache-2.0 | JSON parsing |
| Coil 3 (`coil-compose`, `coil-network-okhttp`) | 3.3.0 | Apache-2.0 | Artwork and station icons |

Build-time only, not in the APK: KSP and the Hilt and Room compilers (Apache-2.0), the Kotlin Compose
and serialization compiler plugins (Apache-2.0), the Android Gradle plugin (Apache-2.0).
Debug builds only: `ui-tooling` (Apache-2.0).
Unit tests only: JUnit 4.13.2 (EPL-1.0) and `kotlinx-coroutines-test` 1.9.0 (Apache-2.0). JUnit is
never linked into the app or the APK, so its licence does not affect the app's licence.

## Libraries in `liboneboard_engine.so` (T25)

Rust crates linked into the library for Android (`cargo tree -p oneboard_engine --features nnue
--target aarch64-linux-android`, 2026-11-12), 34 packages in all. Cargo.lock is in `engine/`.

| Crate | Version | Licence |
|-|-|-|
| `oneboard_engine` (bridge), `oppochess` (engine) | 0.1.0 | GPL-3.0-or-later (this project) |
| `jni` and its `jni-sys`, `jni-macros`, `jni-sys-macros`, `simd_cesu8`, `simdutf8`, `combine`, `bytes`, `memchr`, `log`, `cfg-if`, `thiserror`, `thiserror-impl` | 0.22.4 and dependencies | MIT or Apache-2.0 (`combine`, `bytes`: MIT; `memchr`: Unlicense or MIT) |
| `rand`, `rand_core`, `rand_chacha`, `ppv-lite86`, `getrandom`, `libc`, `zerocopy` | 0.8.6 (rand) | MIT or Apache-2.0 (`zerocopy`: BSD-2-Clause or Apache-2.0 or MIT) |
| `cc`, `find-msvc-tools`, `shlex`, `walkdir`, `same-file` (build time) | 1.2.65 (cc) | MIT or Apache-2.0 (`walkdir`, `same-file`: Unlicense or MIT) |
| `proc-macro2`, `quote`, `syn` (2.x and 3.x), `unicode-ident`, `rustc_version`, `semver` (build time) | | MIT or Apache-2.0 (`unicode-ident`: also Unicode-3.0, a permissive licence) |

Not in the phone build: `rusqlite`, `shakmaty`, `shakmaty-syzygy` and `libloading` (optional or
Windows-only features that are off). The C++ code is Stockfish (see above); the C++ runtime is
linked statically from the Android NDK (LLVM `libc++`, Apache-2.0 with LLVM exceptions).

## Tools that are not shipped

Rust, `cargo-ndk`, the Android NDK, Python 3 (standard library only) and `zstd` build the engine
and the puzzle file on the developer's machine. None of them is part of the repository's code or
the APK.

## Licence check result (AC-38, NFR-L2)

No dependency in the APK or in the native library has a licence that is incompatible with
GPL-3.0-or-later: the licences found are Apache-2.0, MIT, BSD-2-Clause, Unlicense, Unicode-3.0 and
CC0-1.0 (networks, one music track, puzzles, sounds), CC BY 4.0 (two music tracks) and GPL-3.0
(Stockfish). Jamendo songs are streamed under their own Creative Commons licences and are not part of
the repository or the APK. The Spotify App Remote library (proprietary) is not used.
