use jni::objects::JClass;
use jni::sys::{jlong, jstring};
use jni::JNIEnv;
use std::time::{Duration, Instant};

const VERSION: &str = "mindustry-rust 0.1.0";

/// Precise frame-limiter sleep used by mindustry.RustBridge.sleep(ms, ns).
/// Tiny waits (< 2ms) are skipped entirely so the swap chain's vsync controls
/// pacing instead of an overshooting Java Thread.sleep missing a vsync boundary.
/// Longer waits sleep coarsely and busy-spin the final millisecond for accuracy.
#[no_mangle]
pub extern "system" fn Java_mindustry_RustBridge_nativeSleepNanos(_env: JNIEnv, _class: JClass, nanos: jlong) {
    if nanos <= 0 {
        return;
    }
    let total = nanos as u64;
    if total < 2_000_000 {
        return;
    }
    let spin = 1_000_000u64.min(total / 4);
    let coarse = total - spin;
    let start = Instant::now();
    if coarse > 0 {
        std::thread::sleep(Duration::from_nanos(coarse));
    }
    let target = start + Duration::from_nanos(total);
    while Instant::now() < target {
        std::hint::spin_loop();
    }
}

#[no_mangle]
pub extern "system" fn Java_mindustry_RustBridge_nativeVersion(mut env: JNIEnv, _class: JClass) -> jstring {
    match env.new_string(VERSION) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}
