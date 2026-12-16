# OneBoard Chess

Android app that plays chess against a Rust engine, solves Lichess puzzles, and plays music during a game. Chess, puzzles, and the included tracks work offline.

Copyright (C) 2026 qm1719.

This program is free software: you can redistribute it and/or modify it under the terms of the GNU
General Public License as published by the Free Software Foundation, either version 3 of the License,
or (at your option) any later version (GPL-3.0-or-later, full text in `LICENSE`). It is distributed
WITHOUT ANY WARRANTY. The app contains Stockfish code (GPL-3.0-or-later, the Stockfish developers);
see `THIRD_PARTY_NOTICES.md`.

Levels 1 to 6 use the engine evaluation. Levels 7 and 8 use Stockfish NNUE networks. Those networks
are 112 MB, they ship inside the APK, and the app copies them to storage the first time a level 7 or
level 8 game starts. The Stockfish code is why the whole app is GPL-3.0-or-later, and the networks
are why the APK is about 100 MB.

## Requirements

The table lists the two build paths. The first path is enough for a normal app build.

| | Needs | Builds |
|-|-|-|
| **App build** | WSL with bash or zsh, JDK 17 or newer, Android SDK with platform 37 | The app, using the committed `liboneboard_engine.so` files |
| **Engine rebuild** | the app-build tools, plus Rust stable, `cargo-ndk`, and Android NDK r28 or newer | The two `.so` files, then the app |

A default Gradle build uses the committed libraries. Pass `-PbuildEngine=true` when you want Gradle
to run Cargo through `scripts/build-engine.sh` before compiling the app. A fresh clone therefore
builds with JDK and the Android SDK.

## Setup

Create `local.properties` in the project root. Git ignores that file, so keep it on your machine:

```properties
sdk.dir=/home/<you>/Android/Sdk
# Optional. Needed for the online music tab (FR-24):
JAMENDO_CLIENT_ID=
```

The Jamendo `client_id` is read through `BuildConfig.JAMENDO_CLIENT_ID` and stays out of the logs.

## Commands

```bash
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk, the installable debug build
./gradlew assembleRelease        # app-release-unsigned.apk; the project leaves signing to you
./gradlew testDebugUnitTest
./gradlew lintDebug
```

## Engine (native library)

The Rust engine ships as `liboneboard_engine.so` for `arm64-v8a` and `x86_64`. Those files are
committed in `app/src/main/jniLibs/`. The default Gradle build uses them and needs JDK plus the
Android SDK. `engine/BUILD_INFO.txt` records the toolchain and the SHA-256 of each library.

Rebuild the libraries after you change `engine/`. Install the toolchain once:

```bash
rustup target add aarch64-linux-android x86_64-linux-android
cargo install cargo-ndk
sdkmanager "ndk;30.0.16248370"   # any NDK r28 or newer
```

Then:

```bash
scripts/build-engine.sh                   # writes jniLibs/ and engine/BUILD_INFO.txt
./gradlew assembleDebug -PbuildEngine=true   # runs the script, then builds the app
cd engine && cargo test                   # engine and bridge host tests
```

The script finds the NDK through `ANDROID_NDK_HOME`, or through the newest `ndk/*` under `sdk.dir`.
It builds with the `nnue` feature, which compiles the Stockfish C++ code, so the NDK clang is
required as well. After a rebuild, commit the two `.so` files and `engine/BUILD_INFO.txt` together.
`sha256sum app/src/main/jniLibs/*/liboneboard_engine.so` must match the checksums in that file.

Run engine tests on the PC with:

```bash
cd engine
cargo test                    # host tests for the default engine build
cargo test --features nnue    # builds the Stockfish code; needs the two networks, see engine/README.md
```

## Puzzles file

`app/src/main/assets/puzzles/puzzles_v1.csv` holds 3,996 puzzles from the Lichess database under CC0.
That CSV and its `manifest.json` are committed, and the app reads puzzles from those assets. Replay
every shipped puzzle on the engine with `cd engine && cargo test -p tools`.

## Online music (optional)

The app builds when `JAMENDO_CLIENT_ID` is empty. The Songs tab then reports that online songs need
a client id, and Radio still works. Jamendo songs and radio stations stream during playback and stay
off disk.

## Licences

`LICENSE` is the GPL-3.0 text. `THIRD_PARTY_NOTICES.md` lists Stockfish and its networks, the
puzzles, the music and sounds, and every library with its licence. The same credits are in the
app under Settings, About and credits.
