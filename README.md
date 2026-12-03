# OneBoard Chess

Android app: play chess against a Rust engine, solve Lichess puzzles, and listen to music while playing. Offline-first.

Copyright (C) 2026 qm1719.

This program is free software: you can redistribute it and/or modify it under the terms of the GNU
General Public License as published by the Free Software Foundation, either version 3 of the License,
or (at your option) any later version (GPL-3.0-or-later, full text in `LICENSE`). It is distributed
WITHOUT ANY WARRANTY. The app contains Stockfish code (GPL-3.0-or-later, the Stockfish developers);
see `THIRD_PARTY_NOTICES.md`.

Levels 1–6 use the engine's own evaluation. Levels 7–8 use Stockfish's NNUE networks (112 MB, shipped
inside the APK and copied to app storage the first time a level-7 or level-8 game starts). That is
why the whole app is GPL-3.0-or-later and why the APK is about 100 MB (`docs/test/size-report.md`).

## Requirements

Two ways to build. Most people need only the first.

| | Needs | Builds |
|-|-|-|
| **Without Rust** (normal) | WSL (bash or zsh), JDK 17 or newer, Android SDK with platform 37 | The app, using the committed `liboneboard_engine.so` files |
| **With Rust** (only after changing `engine/`) | the above, plus Rust stable, `cargo-ndk`, Android NDK r28 or newer | The two `.so` files, then the app |

Gradle never calls Cargo unless you pass `-PbuildEngine=true`, so a clean clone builds with no Rust
installed.

## Setup

Create `local.properties` in the project root (it is gitignored, never commit it):

```properties
sdk.dir=/home/<you>/Android/Sdk
# Optional, needed only for the online music tab (FR-24):
JAMENDO_CLIENT_ID=
```

The Jamendo `client_id` is read through `BuildConfig.JAMENDO_CLIENT_ID` and is never logged.

## Commands

```bash
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk (install this one)
./gradlew assembleRelease        # app-release-unsigned.apk: no signing config in the project
./gradlew testDebugUnitTest
./gradlew lintDebug
```

Sizes of the APKs and of each library against the limits: `docs/test/size-report.md`.

## Engine (native library)

The Rust engine ships as `liboneboard_engine.so` for `arm64-v8a` and `x86_64`, committed in
`app/src/main/jniLibs/`. Gradle does not run Cargo, so the app builds with JDK and the Android SDK only.
`engine/BUILD_INFO.txt` records the toolchain and the SHA-256 of each library.

To rebuild the libraries (only after changing `engine/`), install once:

```bash
rustup target add aarch64-linux-android x86_64-linux-android
cargo install cargo-ndk
sdkmanager "ndk;30.0.16248370"   # any NDK r28 or newer
```

Then:

```bash
scripts/build-engine.sh                   # writes jniLibs/ and engine/BUILD_INFO.txt
./gradlew assembleDebug -PbuildEngine=true   # or: run the script before every build
cd engine && cargo test                   # engine and bridge host tests
```

The script finds the NDK through `ANDROID_NDK_HOME`, or the newest `ndk/*` under `sdk.dir`.
It builds with the `nnue` feature (Stockfish C++ code), so it also needs the NDK's clang. After a
rebuild, commit the two `.so` files and `engine/BUILD_INFO.txt` together; `sha256sum
app/src/main/jniLibs/*/liboneboard_engine.so` must match the checksums in that file.

Engine tests on the PC (no phone needed):

```bash
cd engine
cargo test                    # fast, no C++
cargo test --features nnue    # builds the Stockfish code; needs the two networks, see engine/README.md
```

## Puzzles file

`app/src/main/assets/puzzles/puzzles_v1.csv` (3,996 puzzles from the Lichess database, CC0) and its
`manifest.json` are committed; the app never downloads puzzles. To rebuild them you need `curl`,
`zstd`, Python 3 and Rust; the full command list is in `tools/puzzles/README.md`. The check that
every shipped puzzle replays on the engine is `cd engine && cargo test -p tools`.

## Online music (optional)

Without a `JAMENDO_CLIENT_ID` the app still builds: the Songs tab then says online songs are not
set up, and Radio works. Songs and radio stations are streamed only, never saved.

## Licences

`LICENSE` is the GPL-3.0 text. `THIRD_PARTY_NOTICES.md` lists Stockfish and its networks, the
puzzles, the music and sounds, and every library with its licence. The same credits are in the
app under Settings → About and credits.

## Docs

- Spec (acceptance baseline): `docs/spec/`
- Work queue: `TASKS.md`
- Agent rules: `AGENTS.md`
