//! NNUE backend:
//! - Windows MSVC: MinGW-built `sf_nnue_bridge.dll` (MSVC static NNUE segfaults).
//! - Linux / Android / Windows GNU: static `nnue_eval` via cc.
//!
//! Stockfish sources: `../stockfish/src` (workspace `engine/stockfish`).
//! Without the `nnue` feature nothing is compiled here.

use std::env;
use std::fs;
use std::path::{Path, PathBuf};
use std::process::Command;

fn main() {
    println!("cargo:rustc-check-cfg=cfg(oppochess_nnue_dynamic)");
    if env::var("CARGO_FEATURE_NNUE").is_err() {
        println!("cargo:warning=building without nnue feature (no C++)");
        return;
    }

    let manifest = PathBuf::from(env::var("CARGO_MANIFEST_DIR").unwrap());
    let workspace = manifest.parent().expect("oppochess must live in the engine workspace");
    let sf = workspace.join("stockfish/src");
    let cpp = manifest.join("cpp");

    if !sf.is_dir() {
        panic!("Stockfish sources not found at {}", sf.display());
    }

    let is_windows = env::var("CARGO_CFG_TARGET_OS")
        .map(|e| e == "windows")
        .unwrap_or(false);

    // MSVC and MinGW static NNUE both crash on Windows; use MinGW DLL (same as Python).
    if is_windows {
        let out_dll = PathBuf::from(env::var("OUT_DIR").unwrap()).join("sf_nnue_bridge.dll");
        build_windows_dll(&cpp, &sf, &out_dll);
        println!("cargo:rustc-cfg=oppochess_nnue_dynamic");
        println!("cargo:rustc-env=OPPOCHESS_NNUE_DLL={}", out_dll.display());

        if let Ok(profile) = env::var("PROFILE") {
            let target_dll = workspace.join("target").join(&profile).join("sf_nnue_bridge.dll");
            if let Some(parent) = target_dll.parent() {
                let _ = fs::create_dir_all(parent);
            }
            let _ = fs::copy(&out_dll, &target_dll);
            println!("cargo:warning=copied NNUE DLL to {}", target_dll.display());
        }
        return;
    }

    build_static_nnue(&sf, &cpp);
}

/// The Windows DLL is built without NNUE_EMBEDDING_OFF, so INCBIN needs the two
/// file names to exist. Empty placeholders go in OUT_DIR, never in the sources.
fn ensure_incbin_placeholders(dir: &Path) {
    for name in ["nn-c288c895ea92.nnue", "nn-37f18f62d772.nnue"] {
        let p = dir.join(name);
        if !p.is_file() {
            let _ = fs::write(&p, []);
            println!("cargo:warning=created placeholder {}", p.display());
        }
    }
}

fn stockfish_sources(sf: &Path) -> Vec<PathBuf> {
    [
        "benchmark.cpp",
        "bitboard.cpp",
        "engine.cpp",
        "evaluate.cpp",
        "memory.cpp",
        "misc.cpp",
        "movegen.cpp",
        "movepick.cpp",
        "position.cpp",
        "score.cpp",
        "search.cpp",
        "thread.cpp",
        "timeman.cpp",
        "tt.cpp",
        "tune.cpp",
        "uci.cpp",
        "ucioption.cpp",
        "syzygy/tbprobe.cpp",
        "nnue/network.cpp",
        "nnue/nnue_accumulator.cpp",
        "nnue/nnue_misc.cpp",
        "nnue/features/full_threats.cpp",
        "nnue/features/half_ka_v2_hm.cpp",
    ]
    .iter()
    .map(|rel| sf.join(rel))
    .collect()
}

fn gxx_path() -> PathBuf {
    if let Ok(p) = env::var("OPPOCHESS_GXX") {
        if !p.trim().is_empty() {
            return PathBuf::from(p);
        }
    }
    PathBuf::from(r"C:\msys64\ucrt64\bin\g++.exe")
}

fn build_windows_dll(cpp: &Path, sf: &Path, out_dll: &Path) {
    let bridge = cpp.join("sf_nnue_bridge.cpp");
    if !bridge.is_file() {
        panic!("Missing {}", bridge.display());
    }

    let gxx = gxx_path();
    if !gxx.is_file() {
        panic!(
            "MSYS2 g++ not found at {} — install MSYS2 ucrt64 g++ or set OPPOCHESS_GXX",
            gxx.display()
        );
    }

    let out_dir = PathBuf::from(env::var("OUT_DIR").unwrap());
    ensure_incbin_placeholders(&out_dir);

    let mut cmd = Command::new(&gxx);
    cmd.current_dir(&out_dir);
    cmd.arg("-shared")
        .arg("-O3")
        .arg("-std=c++17")
        .arg("-DNDEBUG")
        .arg("-DUSE_SSE2")
        .arg("-msse2")
        .arg("-I")
        .arg(sf)
        .arg("-I")
        .arg(sf.join("incbin"))
        .arg("-static-libgcc")
        .arg("-static-libstdc++")
        .arg("-o")
        .arg(out_dll)
        .arg(&bridge);

    for src in stockfish_sources(sf) {
        cmd.arg(src);
    }

    println!("cargo:warning=building sf_nnue_bridge.dll with {}", gxx.display());
    let status = cmd.status().expect("run g++");
    if !status.success() {
        panic!("g++ failed building sf_nnue_bridge.dll (status={status})");
    }
    if !out_dll.is_file() {
        panic!("g++ did not produce {}", out_dll.display());
    }
}

fn build_static_nnue(sf: &Path, cpp: &Path) {
    let target = env::var("TARGET").unwrap_or_default();
    let host = env::var("HOST").unwrap_or_default();
    let is_msvc = env::var("CARGO_CFG_TARGET_ENV")
        .map(|e| e == "msvc")
        .unwrap_or(false);

    let mut build = cc::Build::new();
    build.cpp(true);
    build.std("c++17");
    build.warnings(false);
    build.include(sf);
    build.include(sf.join("incbin"));
    build.include(cpp);
    build.define("NDEBUG", None);
    build.define("NNUE_EMBEDDING_OFF", None);

    if target.contains("aarch64") {
        build.define("USE_NEON", "8");
        build.define("USE_POPCNT", None);
    } else if target.contains("arm") {
        build.define("USE_NEON", "7");
        build.define("USE_POPCNT", None);
        if !is_msvc {
            build.flag("-mfpu=neon");
        }
    } else if target.contains("x86") || target.contains("i686") {
        build.define("USE_SSE2", None);
        build.define("USE_POPCNT", None);
        if is_msvc {
            build.flag("/arch:SSE2");
        } else {
            build.flag("-msse2");
        }
    }

    if is_msvc {
        build.flag("/EHsc");
    } else {
        build.flag("-Wno-unused-parameter");
        if !host.contains("windows") {
            build.flag("-fPIC");
        }
    }

    // Android: link the static C++ runtime so the app needs no libc++_shared.so
    // (architecture.md §4.3). cc defaults to c++_shared on Android.
    let is_android = env::var("CARGO_CFG_TARGET_OS").map(|e| e == "android").unwrap_or(false);
    if is_android {
        build.cpp_link_stdlib("c++_static");
    }

    build.file(cpp.join("nnue_eval.cpp"));
    for src in stockfish_sources(sf) {
        build.file(src);
    }

    println!("cargo:rerun-if-changed=cpp/nnue_eval.cpp");
    println!("cargo:rerun-if-changed=cpp/nnue_eval.h");
    rerun_if_changed_tree(sf);

    // NNUE_EMBEDDING_OFF: no INCBIN, so no placeholder files and no chdir.
    build.compile("nnue_eval");

    // The NDK's libc++_static.a leaves the C++ ABI (exceptions, std::runtime_error, …) to
    // libc++abi.a; without it the .so has unresolved symbols and fails to load on the device.
    if is_android {
        println!("cargo:rustc-link-lib=c++abi");
    }
}

fn rerun_if_changed_tree(dir: &Path) {
    if let Ok(entries) = fs::read_dir(dir) {
        for entry in entries.flatten() {
            let p = entry.path();
            if p.is_dir() {
                rerun_if_changed_tree(&p);
            } else if p.extension().is_some_and(|e| e == "h" || e == "cpp") {
                println!("cargo:rerun-if-changed={}", p.display());
            }
        }
    }
}
