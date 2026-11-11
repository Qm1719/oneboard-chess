//! Stockfish NNUE (mirrors engine/sf_nnue_bridge).
//!
//! Windows MSVC: loads MinGW `sf_nnue_bridge.dll` at runtime.
//! Other targets: static C++ link via `nnue_eval`.
//!
//! The network is never searched for: the caller passes its path to
//! `load_network` (or `Nnue::open`). Until then NNUE is unavailable.

use std::collections::{HashMap, VecDeque};
use std::sync::Mutex;

static CACHE: Mutex<Option<NnueCache>> = Mutex::new(None);

#[cfg(all(feature = "nnue", oppochess_nnue_dynamic))]
mod backend {
    use super::*;
    use libloading::{Library, Symbol};
    use std::ffi::CString;
    use std::path::PathBuf;
    use std::os::raw::c_char;
    use std::sync::OnceLock;

    type InitFn = unsafe extern "C" fn(*const c_char) -> i32;
    type EvalFenFn = unsafe extern "C" fn(*const c_char) -> i32;
    type CloseFn = unsafe extern "C" fn();

    struct DynApi {
        _lib: Library,
        init: InitFn,
        eval_fen: EvalFenFn,
        close: CloseFn,
    }

    static API: OnceLock<Result<DynApi, String>> = OnceLock::new();

    fn dll_candidates() -> Vec<PathBuf> {
        let mut out = Vec::new();
        if let Ok(p) = std::env::var("OPPOCHESS_NNUE_DLL") {
            let t = p.trim();
            if !t.is_empty() {
                out.push(PathBuf::from(t));
            }
        }
        out.push(PathBuf::from(env!("OPPOCHESS_NNUE_DLL")));
        if let Ok(exe) = std::env::current_exe() {
            if let Some(dir) = exe.parent() {
                out.push(dir.join("sf_nnue_bridge.dll"));
            }
        }
        out
    }

    fn load_api() -> Result<&'static DynApi, String> {
        API.get_or_init(|| {
            let mut last_err = String::new();
            for path in dll_candidates() {
                if !path.is_file() {
                    continue;
                }
                match unsafe { Library::new(path.as_os_str()) } {
                    Ok(lib) => {
                        let init_sym: Symbol<InitFn> = unsafe {
                            lib.get(b"sf_nnue_init\0")
                                .map_err(|e| format!("sf_nnue_init: {e}"))?
                        };
                        let eval_sym: Symbol<EvalFenFn> = unsafe {
                            lib.get(b"sf_nnue_eval_cp_fen\0")
                                .map_err(|e| format!("sf_nnue_eval_cp_fen: {e}"))?
                        };
                        let close_sym: Symbol<CloseFn> = unsafe {
                            lib.get(b"sf_nnue_close\0")
                                .map_err(|e| format!("sf_nnue_close: {e}"))?
                        };
                        let init_fn = *init_sym;
                        let eval_fn = *eval_sym;
                        let close_fn = *close_sym;
                        return Ok(DynApi {
                            _lib: lib,
                            init: init_fn,
                            eval_fen: eval_fn,
                            close: close_fn,
                        });
                    }
                    Err(e) => {
                        last_err = format!("load {}: {e}", path.display());
                    }
                }
            }
            Err(if last_err.is_empty() {
                format!(
                    "sf_nnue_bridge.dll not found; tried: {}",
                    dll_candidates()
                        .iter()
                        .map(|p| p.display().to_string())
                        .collect::<Vec<_>>()
                        .join(", ")
                )
            } else {
                last_err
            })
        })
        .as_ref()
        .map_err(|e| e.clone())
    }

    pub fn init(evalfile_path: &str) -> Result<(), String> {
        let api = load_api()?;
        let c = CString::new(evalfile_path).map_err(|e| e.to_string())?;
        let rc = unsafe { (api.init)(c.as_ptr()) };
        if rc != 0 {
            return Err(format!("sf_nnue_init failed (rc={rc}) for {evalfile_path}"));
        }
        Ok(())
    }

    pub fn eval_cp_fen(fen: &str) -> Result<i32, String> {
        let api = load_api()?;
        let c = CString::new(fen).map_err(|e| e.to_string())?;
        Ok(unsafe { (api.eval_fen)(c.as_ptr()) })
    }

    pub fn close_loaded() {
        if let Some(Ok(api)) = API.get() {
            unsafe { (api.close)() };
        }
    }
}

#[cfg(all(feature = "nnue", not(oppochess_nnue_dynamic)))]
mod backend {
    mod ffi {
        use std::os::raw::c_char;

        unsafe extern "C" {
            pub fn sf_nnue_init(evalfile_path: *const c_char) -> i32;
            pub fn sf_nnue_eval_cp_fen(fen: *const c_char) -> i32;
            pub fn sf_nnue_close();
        }
    }

    pub fn init(evalfile_path: &str) -> Result<(), String> {
        let c = std::ffi::CString::new(evalfile_path).map_err(|e| e.to_string())?;
        let rc = unsafe { ffi::sf_nnue_init(c.as_ptr()) };
        if rc != 0 {
            return Err(format!("sf_nnue_init failed (rc={rc}) for {evalfile_path}"));
        }
        Ok(())
    }

    pub fn eval_cp_fen(fen: &str) -> Result<i32, String> {
        let c = std::ffi::CString::new(fen).map_err(|e| e.to_string())?;
        Ok(unsafe { ffi::sf_nnue_eval_cp_fen(c.as_ptr()) })
    }

    pub fn close_loaded() {
        unsafe { ffi::sf_nnue_close() };
    }
}

#[cfg(not(feature = "nnue"))]
mod backend {
    pub fn init(_: &str) -> Result<(), String> {
        Err("built without nnue feature".into())
    }
    pub fn eval_cp_fen(_: &str) -> Result<i32, String> {
        Err("built without nnue feature".into())
    }
    pub fn close_loaded() {}
}

struct NnueCache {
    loaded: bool,
    eval_cache: HashMap<u64, i32>,
    order: VecDeque<u64>,
    max: usize,
}

impl NnueCache {
    fn open(net_path: &str) -> Result<Self, String> {
        // The C++ loader does not report a missing file, so check it here.
        if !std::path::Path::new(net_path).is_file() {
            return Err(format!("nnue file missing: {net_path}"));
        }
        backend::init(net_path)?;
        Ok(Self {
            loaded: true,
            eval_cache: HashMap::new(),
            order: VecDeque::new(),
            max: 50_000,
        })
    }

    fn eval_cp_white(&mut self, fen: &str) -> Result<i32, String> {
        if !self.loaded {
            return Err("nnue not loaded".into());
        }
        backend::eval_cp_fen(fen)
    }
}

/// True once a network has been loaded with `load_network` or `Nnue::open`.
pub fn nnue_available() -> bool {
    if env_false("SF_NNUE") {
        return false;
    }
    CACHE
        .lock()
        .map(|g| g.as_ref().is_some_and(|c| c.loaded))
        .unwrap_or(false)
}

/// Loads the big network from `big_net_path`; the small network must sit in the
/// same directory. Does nothing if a network is already loaded.
pub fn load_network(big_net_path: &str) -> Result<(), String> {
    let mut g = CACHE.lock().unwrap();
    if g.as_ref().is_some_and(|c| c.loaded) {
        return Ok(());
    }
    *g = Some(NnueCache::open(big_net_path)?);
    Ok(())
}

fn env_false(name: &str) -> bool {
    match std::env::var(name) {
        Ok(v) => matches!(
            v.trim().to_ascii_lowercase().as_str(),
            "0" | "false" | "no" | "off"
        ),
        Err(_) => false,
    }
}

fn blend_alpha() -> f64 {
    std::env::var("SF_NNUE_BLEND")
        .ok()
        .and_then(|s| s.parse::<f64>().ok())
        .unwrap_or(1.0_f64)
        .clamp(0.0, 1.0)
}

fn ensure_cache() -> Result<(), String> {
    let g = CACHE.lock().unwrap();
    if g.is_some() {
        return Ok(());
    }
    Err("nnue network not loaded".into())
}

pub fn eval_white_cp_fen(key: u64, fen: &str, disabled: bool) -> Option<i32> {
    if disabled || env_false("SF_NNUE") {
        return None;
    }
    ensure_cache().ok()?;
    let mut g = CACHE.lock().unwrap();
    let cache = g.as_mut()?;
    if let Some(&cp) = cache.eval_cache.get(&key) {
        return Some(cp);
    }
    let cp = cache.eval_cp_white(fen).ok()?;
    cache.eval_cache.insert(key, cp);
    cache.order.push_back(key);
    while cache.order.len() > cache.max {
        if let Some(old) = cache.order.pop_front() {
            cache.eval_cache.remove(&old);
        }
    }
    Some(cp)
}

pub fn eval_white_cp_for_pos(
    key: u64,
    fen: &str,
    baseline_white: i32,
    disabled: bool,
) -> i32 {
    let Some(sf_cp) = eval_white_cp_fen(key, fen, disabled) else {
        return baseline_white;
    };
    let a = blend_alpha();
    ((1.0 - a) * baseline_white as f64 + a * sf_cp as f64) as i32
}

pub struct Nnue;

impl Nnue {
    pub fn open(net_path: &str) -> Result<Self, String> {
        let mut g = CACHE.lock().unwrap();
        *g = Some(NnueCache::open(net_path)?);
        Ok(Self)
    }

    pub fn eval_cp_white(&self, fen: &str) -> Result<i32, String> {
        let mut g = CACHE.lock().unwrap();
        let cache = g.as_mut().ok_or_else(|| "nnue not initialized".to_string())?;
        cache.eval_cp_white(fen)
    }
}

impl Drop for Nnue {
    fn drop(&mut self) {
        let mut g = CACHE.lock().unwrap();
        if let Some(ref mut c) = *g {
            if c.loaded {
                backend::close_loaded();
                c.loaded = false;
            }
        }
        *g = None;
    }
}
