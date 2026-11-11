//! JNI wrappers for `com.phubv.oneboard.data.engine.NativeBridge` (`api.md` §2).
//!
//! Thin: read the Java strings, call the plain function, return a Java string. The plain
//! functions catch their own panics; `EnvUnowned::with_env` also wraps each call in
//! `catch_unwind`, so nothing can unwind into the JVM. A JNI failure (for example a null
//! string) throws a `RuntimeException` in Kotlin.

use jni::errors::{Result, ThrowRuntimeExAndDefault};
use jni::objects::{JClass, JString};
use jni::sys::{jint, jlong};
use jni::EnvUnowned;

#[no_mangle]
pub extern "system" fn Java_com_phubv_oneboard_data_engine_NativeBridge_nativeVersion<'l>(
    mut env: EnvUnowned<'l>,
    _class: JClass<'l>,
) -> JString<'l> {
    env.with_env(|env| -> Result<_> { env.new_string(crate::guarded(crate::version_str)) })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_com_phubv_oneboard_data_engine_NativeBridge_nativeSnapshot<'l>(
    mut env: EnvUnowned<'l>,
    _class: JClass<'l>,
    start_fen: JString<'l>,
    moves_uci: JString<'l>,
) -> JString<'l> {
    env.with_env(|env| -> Result<_> {
        let fen = start_fen.try_to_string(env)?;
        let moves = moves_uci.try_to_string(env)?;
        env.new_string(crate::snapshot_str(&fen, &moves))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_com_phubv_oneboard_data_engine_NativeBridge_nativeBestMove<'l>(
    mut env: EnvUnowned<'l>,
    _class: JClass<'l>,
    start_fen: JString<'l>,
    moves_uci: JString<'l>,
    level: jint,
    search_id: jlong,
) -> JString<'l> {
    env.with_env(|env| -> Result<_> {
        let fen = start_fen.try_to_string(env)?;
        let moves = moves_uci.try_to_string(env)?;
        env.new_string(crate::best_move_str(&fen, &moves, level, search_id))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_com_phubv_oneboard_data_engine_NativeBridge_nativeStop<'l>(
    mut env: EnvUnowned<'l>,
    _class: JClass<'l>,
    search_id: jlong,
) {
    env.with_env(|_env| -> Result<_> {
        crate::stop(search_id);
        Ok(())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_com_phubv_oneboard_data_engine_NativeBridge_nativePerft<'l>(
    mut env: EnvUnowned<'l>,
    _class: JClass<'l>,
    fen: JString<'l>,
    depth: jint,
) -> jlong {
    env.with_env(|env| -> Result<_> {
        let fen = fen.try_to_string(env)?;
        Ok(crate::perft(&fen, depth))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_com_phubv_oneboard_data_engine_NativeBridge_nativeInitNnue<'l>(
    mut env: EnvUnowned<'l>,
    _class: JClass<'l>,
    big_net_path: JString<'l>,
) -> JString<'l> {
    env.with_env(|env| -> Result<_> {
        let path = big_net_path.try_to_string(env)?;
        env.new_string(crate::guarded(|| crate::init_nnue_str(&path)))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}
