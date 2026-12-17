//! Android JNI integration points for libdoom_rust.so.

use core::ffi::c_void;

/// Returns the Rust DOOM engine ABI version to Android Kotlin host.
///
/// # Safety
/// Called by the Android JVM via JNI with valid JNIEnv and jclass pointers.
#[no_mangle]
pub unsafe extern "C" fn Java_com_example_doomport_NativeBridge_engineAbiVersion(
    _env: *mut c_void,
    _class: *mut c_void,
) -> i32 {
    110
}
