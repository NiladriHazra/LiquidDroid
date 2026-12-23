// SPDX-License-Identifier: Apache-2.0
//! Read an sRGB probe strip after Android has signaled its rendering fence.
//! No Java arrays are pinned while the driver maps or unmaps the buffer.
#![cfg_attr(target_os = "android", no_std)]

const SIDE: usize = 16;
const MAX_TILES: usize = 16;
const MAX_PIXELS: usize = SIDE * SIDE * MAX_TILES;
const RGBA_8888: u32 = 1;
const CPU_READ_MASK: u64 = 0x0f;
const CPU_READ_OFTEN: u64 = 3;
const PROTECTED_CONTENT: u64 = 1 << 14;

// Stable android/hardware_buffer.h AHardwareBuffer_Desc, verified against the NDK in jni.c.
#[repr(C)]
#[derive(Default, Clone, Copy)]
struct Descriptor {
    width: u32,
    height: u32,
    layers: u32,
    format: u32,
    usage: u64,
    stride: u32, // Pixels, not bytes.
    reserved0: u32,
    reserved1: u64,
}

const _: () = assert!(core::mem::size_of::<Descriptor>() == 40);

#[derive(Debug, PartialEq)]
struct Layout {
    row_bytes: usize,
    pixels: usize,
}

impl Descriptor {
    fn layout(self, count: i32, destination_length: i32) -> Option<Layout> {
        if !(1..=MAX_TILES as i32).contains(&count)
            || self.width != SIDE as u32
            || self.layers != 1
            || self.format != RGBA_8888
            || self.usage & CPU_READ_MASK != CPU_READ_OFTEN
            || self.usage & PROTECTED_CONTENT != 0
            || self.stride < self.width
        {
            return None;
        }
        let rows = count as usize * SIDE;
        let pixels = rows * SIDE;
        if !(rows..=SIDE * MAX_TILES).contains(&(self.height as usize))
            || destination_length != pixels as i32
        {
            return None;
        }
        let row_bytes = (self.stride as usize).checked_mul(4)?;
        if row_bytes.checked_mul(rows)? > isize::MAX as usize {
            return None;
        }
        Some(Layout { row_bytes, pixels })
    }
}

#[inline]
fn straight_argb(rgba: [u8; 4]) -> i32 {
    let [r, g, b, a] = rgba;
    match a {
        0 => 0,
        255 => i32::from_be_bytes([a, r, g, b]),
        _ => {
            let alpha = u32::from(a);
            let unpremultiply = |v: u8| ((u32::from(v) * 255 + alpha / 2) / alpha).min(255) as u8;
            i32::from_be_bytes([a, unpremultiply(r), unpremultiply(g), unpremultiply(b)])
        }
    }
}

impl Layout {
    /// # Safety
    /// The checked layout describes a currently locked RGBA_8888 allocation at base.
    /// Every visible row must have 16 initialized pixels, with no alias into destination.
    unsafe fn copy(&self, base: *const u8, destination: &mut [i32]) -> bool {
        if base.is_null() || destination.len() != self.pixels {
            return false;
        }
        for (y, output) in destination.chunks_exact_mut(SIDE).enumerate() {
            // Only borrow visible bytes. The driver need not initialize row padding.
            let row = unsafe {
                let start = base.add(y * self.row_bytes).cast::<[u8; 4]>();
                core::slice::from_raw_parts(start, SIDE)
            };
            for (pixel, rgba) in output.iter_mut().zip(row) {
                *pixel = straight_argb(*rgba);
            }
        }
        true
    }
}

#[cfg(target_os = "android")]
mod android {
    use super::{CPU_READ_OFTEN, Descriptor, MAX_PIXELS};
    use core::{ffi::c_void, ptr};

    type Handle = *mut c_void;

    #[link(name = "android")]
    unsafe extern "C" {
        fn AHardwareBuffer_fromHardwareBuffer(env: Handle, object: Handle) -> Handle;
        fn AHardwareBuffer_describe(buffer: Handle, descriptor: *mut Descriptor);
        fn AHardwareBuffer_lock(
            buffer: Handle,
            usage: u64,
            fence: i32,
            rect: *const c_void,
            address: *mut Handle,
        ) -> i32;
        fn AHardwareBuffer_unlock(buffer: Handle, fence: *mut i32) -> i32;
    }

    unsafe extern "C" {
        fn rd_array_length(env: Handle, out: Handle) -> i32;
        fn rd_copy_pixels(env: Handle, out: Handle, count: i32, pixels: *const i32) -> u8;
    }

    #[link(name = "c")]
    unsafe extern "C" {
        fn abort() -> !;
    }

    #[panic_handler]
    fn panic(_: &core::panic::PanicInfo<'_>) -> ! {
        unsafe { abort() }
    }

    /// # Safety
    /// ART supplies valid JNI references for this call. The caller must hold the buffer
    /// lease exclusively, keep it open, and have waited for its producer fence.
    #[unsafe(no_mangle)]
    pub unsafe extern "system" fn Java_io_github_neoruaa_glasmio_glass_render_LiquidDroidNativeReadback_readNative(
        env: Handle,
        _receiver: Handle,
        source: Handle,
        count: i32,
        destination: Handle,
    ) -> u8 {
        if env.is_null() || source.is_null() || destination.is_null() {
            return 0;
        }
        // The Java local reference owns the handle for this JNI call. No acquire, global
        // reference, cached pointer or release of the caller-owned HardwareBuffer is needed.
        let length = unsafe { rd_array_length(env, destination) };
        let buffer = unsafe { AHardwareBuffer_fromHardwareBuffer(env, source) };
        if buffer.is_null() {
            return 0;
        }
        let mut desc = Descriptor::default();
        unsafe { AHardwareBuffer_describe(buffer, &mut desc) };
        let Some(layout) = desc.layout(count, length) else {
            return 0;
        };
        let mut pixels = [0i32; MAX_PIXELS];
        let mut address = ptr::null_mut();
        // -1 is correct only because the caller has already waited on the render fence.
        if unsafe { AHardwareBuffer_lock(buffer, CPU_READ_OFTEN, -1, ptr::null(), &mut address) }
            != 0
        {
            return 0;
        }
        // Exactly one unlock on every successful lock, including a null mapping. Passing
        // no output fence waits for release here on the worker before returning the lease.
        let copied = unsafe { layout.copy(address.cast(), &mut pixels[..layout.pixels]) };
        let unlocked = unsafe { AHardwareBuffer_unlock(buffer, ptr::null_mut()) } == 0;
        if !copied || !unlocked {
            return 0;
        }
        unsafe { rd_copy_pixels(env, destination, length, pixels.as_ptr()) }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn valid() -> Descriptor {
        Descriptor {
            width: 16,
            height: 256,
            layers: 1,
            format: RGBA_8888,
            usage: CPU_READ_OFTEN | (1 << 9) | (1 << 8),
            stride: 32,
            ..Descriptor::default()
        }
    }

    #[test]
    fn rejects_bad_dimensions_destinations_formats_and_access() {
        let d = valid();
        for invalid in [
            Descriptor { width: 15, ..d },
            Descriptor { width: 17, ..d },
            Descriptor { stride: 15, ..d },
            Descriptor { height: 15, ..d },
            Descriptor { height: 257, ..d },
            Descriptor { format: 2, ..d },
            Descriptor { layers: 2, ..d },
            Descriptor { usage: 2, ..d },
            Descriptor {
                usage: PROTECTED_CONTENT | CPU_READ_OFTEN,
                ..d
            },
        ] {
            assert_eq!(invalid.layout(1, 256), None);
        }
        for count in [i32::MIN, -1, 0, 17, i32::MAX] {
            assert_eq!(d.layout(count, 256), None);
        }
        for length in [-1, 0, 255, 257, i32::MAX] {
            assert_eq!(d.layout(1, length), None);
        }
        assert_eq!(Descriptor { height: 31, ..d }.layout(2, 512), None);
    }

    #[test]
    fn keeps_tile_order_skips_padding_and_ignores_unused_rows() {
        let d = valid();
        let mut input = vec![[255, 1, 2, 255]; d.stride as usize * d.height as usize];
        for (y, row) in input.chunks_exact_mut(d.stride as usize).enumerate() {
            for (x, pixel) in row.iter_mut().take(SIDE).enumerate() {
                *pixel = [x as u8, y as u8, (y / SIDE) as u8, 255];
            }
        }
        assert_eq!(
            d.layout(MAX_TILES as i32, MAX_PIXELS as i32)
                .unwrap()
                .pixels,
            MAX_PIXELS
        );
        for count in 1..=MAX_TILES {
            let n = count * SIDE * SIDE;
            let layout = d.layout(count as i32, n as i32).unwrap();
            let mut result = vec![0i32; n];
            assert!(unsafe { layout.copy(input.as_ptr().cast(), &mut result) });
            for (i, pixel) in result.iter().enumerate() {
                let expected = [255, (i % SIDE) as u8, (i / SIDE) as u8, (i / 256) as u8];
                assert_eq!(pixel.to_be_bytes(), expected);
            }
        }
    }

    #[test]
    fn handles_tightly_packed_rows_and_rejects_null_or_short_output() {
        let d = Descriptor {
            stride: 16,
            height: 16,
            ..valid()
        };
        let layout = d.layout(1, 256).unwrap();
        let input = [[1u8, 2, 3, 255]; 256];
        let mut output = [0i32; 256];
        assert!(!unsafe { layout.copy(core::ptr::null(), &mut output) });
        assert!(!unsafe { layout.copy(input.as_ptr().cast(), &mut output[..255]) });
        assert!(unsafe { layout.copy(input.as_ptr().cast(), &mut output) });
        assert_eq!(output, [0xff010203u32 as i32; 256]);
    }

    #[test]
    fn restores_straight_alpha_without_wrapping_channels() {
        assert_eq!(straight_argb([12, 34, 56, 0]), 0);
        assert_eq!(
            straight_argb([255, 9, 18, 255]).to_be_bytes(),
            [255, 255, 9, 18]
        );
        assert_eq!(
            straight_argb([128, 64, 32, 128]).to_be_bytes(),
            [128, 255, 128, 64]
        );
        assert_eq!(
            straight_argb([255, 4, 0, 1]).to_be_bytes(),
            [1, 255, 255, 0]
        );
        for a in 1..=255u8 {
            for v in 0..=a {
                let expected = (f64::from(v) * 255.0 / f64::from(a)).round() as u8;
                assert_eq!(
                    straight_argb([v, 0, 0, a]).to_be_bytes(),
                    [a, expected, 0, 0]
                );
            }
        }
    }
}
