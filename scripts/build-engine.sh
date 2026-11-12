#!/usr/bin/env bash
# Rebuilds liboneboard_engine.so for arm64-v8a and x86_64 into app/src/main/jniLibs and
# records the toolchain and checksums in engine/BUILD_INFO.txt (architecture.md §4.3, AC-35).
# Built with the `nnue` feature (T26): Stockfish's C++ network code is compiled with the NDK's
# clang (NEON on arm64, SSE2 and POPCNT on x86_64, see engine/oppochess/build.rs) and the
# static C++ runtime, so no libc++_shared.so is shipped. The first build takes a few minutes.
#
# Needs: Rust stable with targets aarch64-linux-android and x86_64-linux-android,
# cargo-ndk (`cargo install cargo-ndk`), Android NDK r28 or newer.
# NDK lookup: $ANDROID_NDK_HOME, else the newest <sdk.dir>/ndk/* (sdk.dir from local.properties
# or $ANDROID_HOME). The app itself builds without any of this: the .so files are committed.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT="$ROOT/app/src/main/jniLibs"
INFO="$ROOT/engine/BUILD_INFO.txt"
LIB="liboneboard_engine.so"
ABIS=(arm64-v8a x86_64)

export PATH="$HOME/.cargo/bin:$PATH"

if [[ -z "${ANDROID_NDK_HOME:-}" ]]; then
  sdk="${ANDROID_HOME:-}"
  if [[ -f "$ROOT/local.properties" ]]; then
    sdk="$(sed -n 's/^sdk\.dir=//p' "$ROOT/local.properties" | tail -n1)"
  fi
  if [[ -n "$sdk" && -d "$sdk/ndk" ]]; then
    ANDROID_NDK_HOME="$(ls -d "$sdk"/ndk/*/ | sort -V | tail -n1)"
    ANDROID_NDK_HOME="${ANDROID_NDK_HOME%/}"
  fi
fi
if [[ -z "${ANDROID_NDK_HOME:-}" || ! -f "$ANDROID_NDK_HOME/source.properties" ]]; then
  echo "error: Android NDK not found; set ANDROID_NDK_HOME or install ndk;<r28+> with sdkmanager" >&2
  exit 1
fi
export ANDROID_NDK_HOME
ndk_rev="$(sed -n 's/^Pkg\.Revision *= *//p' "$ANDROID_NDK_HOME/source.properties")"
if (( ${ndk_rev%%.*} < 28 )); then
  echo "error: NDK $ndk_rev is older than r28 (no 16 KB page alignment by default)" >&2
  exit 1
fi

cd "$ROOT/engine"
FEATURES="nnue"
cargo ndk -t arm64-v8a -t x86_64 -o "$OUT" build --release -p oneboard_engine --features "$FEATURES"

readelf="$(ls "$ANDROID_NDK_HOME"/toolchains/llvm/prebuilt/*/bin/llvm-readelf | head -n1)"
{
  echo "# Written by scripts/build-engine.sh. T25 checks the checksums against the committed files."
  echo "crate=oneboard_engine features=$FEATURES"
  echo "rustc=$(rustc --version)"
  echo "cargo-ndk=$(cargo ndk --version 2>/dev/null | head -n1)"
  echo "ndk=$ndk_rev"
  for abi in "${ABIS[@]}"; do
    so="$OUT/$abi/$LIB"
    # Smallest LOAD segment alignment; 0x4000 (16 KB) or more is required.
    align="$("$readelf" -lW "$so" | awk '$1=="LOAD"{print $NF}' | sort | head -n1)"
    bytes="$(stat -c %s "$so")"
    echo "$abi sha256=$(sha256sum "$so" | cut -d' ' -f1) bytes=$bytes load_align=$align"
    # NFR-Z1: each library at most 4 MB; no dependency on the shared C++ runtime.
    if (( bytes > 4 * 1024 * 1024 )); then
      echo "error: $abi/$LIB is $bytes bytes, over 4 MB" >&2
      exit 1
    fi
    if "$readelf" -dW "$so" | grep -q 'libc++_shared'; then
      echo "error: $abi/$LIB needs libc++_shared.so; the C++ runtime must be static" >&2
      exit 1
    fi
  done
} > "$INFO"
cat "$INFO"
