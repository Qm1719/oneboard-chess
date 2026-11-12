# OneBoard Chess

Android app: play chess against a Rust engine, solve Lichess puzzles, and listen to music while playing. Offline-first.

Copyright (C) 2026 qm1719.

This program is free software: you can redistribute it and/or modify it under the terms of the GNU
General Public License as published by the Free Software Foundation, either version 3 of the License,
or (at your option) any later version (GPL-3.0-or-later, full text in `LICENSE`). It is distributed
WITHOUT ANY WARRANTY. The app contains Stockfish code (GPL-3.0-or-later, the Stockfish developers);
see `THIRD_PARTY_NOTICES.md`.

## Requirements

- WSL (bash or zsh), JDK 17 or newer, Android SDK with platform 37
- Rust is not needed to build the app (the engine libraries are committed from T05 on)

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
./gradlew assembleDebug
./gradlew testDebugUnitTest
./gradlew lintDebug
```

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

## Docs

- Spec (acceptance baseline): `docs/spec/`
- Work queue: `TASKS.md`
- Agent rules: `AGENTS.md`
