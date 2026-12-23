//! Main-looper JNI entry points. Byte arrays are copied with region calls.
//! No references, JNIEnv pointers or pinned Java arrays are retained.
use super::{EVENTS, NEXT, PHOTO, Scene};
use rune_core::android_ffi::{JNI_FALSE, JNI_TRUE, JNIEnv, jboolean, jbyteArray, jobject};
use std::ptr;

#[unsafe(no_mangle)]
extern "system" fn Java_dev_liquiddroid_liquid_NativeScene_drawnFrames(
    _: *mut JNIEnv,
    _: jobject,
) -> i64 {
    super::DRAWN_FRAMES.load(std::sync::atomic::Ordering::Relaxed) as i64
}

// A window chrome override can change Rune's effective color scheme.
// Keep the actual Android setting independent from photo contrast.
#[unsafe(no_mangle)]
extern "system" fn Java_dev_liquiddroid_liquid_NativeScene_appearance(
    _: *mut JNIEnv,
    _: jobject,
    dark: jboolean,
) {
    super::SYSTEM_DARK.set(Some(dark != JNI_FALSE));
    super::APPEARANCE_CHANGED.set(true);
}

// SAFETY: called by ART as NativeScene.submit(ByteArray?, Boolean, ByteArray?). All JNI array accesses
// are bounded by the length returned for the same local reference.
#[unsafe(no_mangle)]
unsafe extern "system" fn Java_dev_liquiddroid_liquid_NativeScene_submit(
    env: *mut JNIEnv,
    _: jobject,
    packet: jbyteArray,
    update_photo: jboolean,
    photo: jbyteArray,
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
    // Publish together only after both inputs validate. Replacing a control
    // never recopies the photo, even if a submission is still pending.
    if update_photo != JNI_FALSE || next.is_none() {
        let bytes = if photo.is_null() || next.is_none() {
            None
        } else {
            let api = unsafe { &**env };
            let n = unsafe { api.GetArrayLength.unwrap()(env, photo) };
            if !(4..=4_194_304).contains(&n) {
                return JNI_FALSE;
            }
            let mut data = vec![0_u8; n as usize];
            unsafe {
                api.GetByteArrayRegion.unwrap()(env, photo, 0, n, data.as_mut_ptr().cast());
            }
            if unsafe { api.ExceptionCheck.unwrap()(env) } != 0
                || !data.starts_with(&[0xff, 0xd8, 0xff])
            {
                return JNI_FALSE;
            }
            Some(data)
        };
        PHOTO.set(Some(bytes));
    }
    NEXT.set(Some(next));
    EVENTS.with_borrow_mut(Vec::clear);
    JNI_TRUE
}

// SAFETY: called by ART as NativeScene.events(). Native storage stays borrowed
// until SetByteArrayRegion copies the entire batch to the new Java byte array.
#[unsafe(no_mangle)]
unsafe extern "system" fn Java_dev_liquiddroid_liquid_NativeScene_events(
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
