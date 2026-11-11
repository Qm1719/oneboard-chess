# OneBoard Chess

Android app: play chess against a Rust engine, solve Lichess puzzles, and listen to music while playing. Offline-first.

Licence: GPL-3.0-or-later (see `LICENSE`). The app will contain Stockfish NNUE code, which is GPL-3.0.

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

## Docs

- Spec (acceptance baseline): `docs/spec/`
- Work queue: `TASKS.md`
- Agent rules: `AGENTS.md`
