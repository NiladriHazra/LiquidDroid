//! Two main-looper JNI entry points. Byte arrays are copied with region calls.
//! No references, JNIEnv pointers or pinned Java arrays are retained.
use super::{EVENTS, NEXT, Scene};
use rune_core::android_ffi::{JNI_FALSE, JNI_TRUE, JNIEnv, jboolean, jbyteArray, jobject};
use std::ptr;

// SAFETY: called by ART as NativeScene.submit(ByteArray?). All JNI array accesses
// are bounded by the length returned for the same local reference.
#[unsafe(no_mangle)]
unsafe extern "system" fn Java_dev_runedroid_liquid_NativeScene_submit(
    env: *mut JNIEnv,
    _: jobject,
    packet: jbyteArray,
) -> jboolean {
    let next = if packet.is_null() {
        None
    } else {
        let api = unsafe { &**env };
        let n = unsafe { api.GetArrayLength.unwrap()(env, packet) };
        if !(1..=1_048_576).contains(&n) {
            return JNI_FALSE;
        }
        let mut bytes = vec![0_u8; n as usize];
        unsafe {
            api.GetByteArrayRegion.unwrap()(env, packet, 0, n, bytes.as_mut_ptr().cast());
        }
        if unsafe { api.ExceptionCheck.unwrap()(env) } != 0 {
            return JNI_FALSE;
        }
        let Some(scene) = Scene::parse(&bytes) else {
            return JNI_FALSE;
        };
        Some(scene)
    };
    NEXT.set(Some(next));
    EVENTS.with_borrow_mut(Vec::clear);
    JNI_TRUE
}

// SAFETY: called by ART as NativeScene.events(). Native storage stays borrowed
// until SetByteArrayRegion copies the entire batch to the new Java byte array.
#[unsafe(no_mangle)]
unsafe extern "system" fn Java_dev_runedroid_liquid_NativeScene_events(
    env: *mut JNIEnv,
    _: jobject,
) -> jbyteArray {
    EVENTS.with_borrow_mut(|bytes| {
        if bytes.is_empty() {
            return ptr::null_mut();
        }
        let api = unsafe { &**env };
        let n = bytes.len() as i32;
        let array = unsafe { api.NewByteArray.unwrap()(env, n) };
        if !array.is_null() {
            unsafe {
                api.SetByteArrayRegion.unwrap()(env, array, 0, n, bytes.as_ptr().cast());
            }
            bytes.clear();
        }
        array
    })
}
