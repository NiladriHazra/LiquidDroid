// Compile this module once in the benchmark and once as a C ABI control library.
#[allow(dead_code)]
#[path = "../../library/glass/src/dynamics.rs"]
mod dynamics;
pub use dynamics::Spring;

#[derive(Copy, Clone)]
pub struct Input {
    pub action: i32,
    pub target: f32,
    pub speed: f32,
    pub seconds: f64,
    pub response: f64,
}

#[inline]
pub fn step(s: &mut Spring, input: Input, out: &mut [f32; 2]) -> i32 {
    match input.action {
        0 => {}
        1 => s.retarget(input.target),
        2 => s.release(input.target, input.speed),
        3 => {
            s.retarget(input.target);
            s.finish();
        }
        _ => return 0,
    }
    s.step(input.seconds, input.response);
    *out = [s.position(), s.speed()];
    if s.active() { 2 } else { 1 }
}

// The Rust implementation keeps its own private layout. Never cast Blood's state
// to a Spring or assume the Rust fields have a particular order.
#[cfg(rust_abi)]
mod shared {
    use super::*;
    use std::ffi::c_void;

    #[unsafe(no_mangle)]
    extern "C" fn ld_rust_new() -> *mut c_void {
        Box::into_raw(Box::new(Spring::at(0.))).cast()
    }

    #[unsafe(no_mangle)]
    unsafe extern "C" fn ld_rust_drop(state: *mut c_void) {
        // The driver owns one ld_rust_new result and releases it exactly once.
        drop(unsafe { Box::from_raw(state.cast::<Spring>()) });
    }

    #[unsafe(no_mangle)]
    unsafe extern "C" fn ld_rust_spring_v1(
        state: *mut c_void,
        action: i32,
        target: f32,
        speed: f32,
        seconds: f64,
        response: f64,
        out: *mut f32,
        len: usize,
    ) -> i32 {
        if len != 2 || state.is_null() || out.is_null() {
            return 0;
        }
        // Same exclusive, non-overlapping storage contract as the Blood export.
        let (spring, pair) =
            unsafe { (&mut *state.cast::<Spring>(), &mut *out.cast::<[f32; 2]>()) };
        step(
            spring,
            Input {
                action,
                target,
                speed,
                seconds,
                response,
            },
            pair,
        )
    }
}
