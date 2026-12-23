# Rust probe reader

This optional Android 14+ helper reads a rendered 16-pixel-wide sRGB strip on a worker thread. It maps the existing hardware buffer directly to avoid creating a hardware bitmap and copying it to a software bitmap. The same luminance calculation and adaptive color thresholds apply to both readback paths.

## Build and validate

Use the repository's pinned Rust toolchain with its `aarch64-linux-android` target and the Android NDK. From the repository root, run

```sh
bash scripts/optics/native/build.sh
rustc --edition=2024 --test -D warnings scripts/optics/native/readback.rs \
  -o scripts/optics/native/build/test-readback
scripts/optics/native/build/test-readback
```

The default output is `scripts/optics/native/build/jni/arm64-v8a/libliquiddroid_optics.so`. Pass a different JNI library root as the first argument when staging artifacts. The script checks the exported method. It uses a small NDK adapter for typed JNI array operations, with no Cargo dependencies.

## Caller contract

- Compile `LiquidDroidNativeReadback.kt` in the same graphics module as the Android readback worker. Package the shared library for arm64. If it is missing, the bridge reports that native reads are unavailable.
- Request `HardwareBuffer.USAGE_CPU_READ_OFTEN` in addition to the existing GPU flags only when the bridge is available and the full usage combination is supported. If allocation fails, retry with the GPU flags alone.
- Wait for a successful render result and a signaled fence. Hold the buffer exclusively throughout the call. The worker calls `LiquidDroidNativeReadback.read(buffer, count)` before wrapping the buffer as a bitmap. A null result selects the existing bitmap path.
- Each sample occupies 16 × 16 consecutive pixels. The reader checks the native format, height, stride, access flags and destination length. It skips driver padding, restores straight-alpha ARGB, unlocks the buffer and then copies only the requested pixels into the Java array.
- No permissions or retained native buffer references are involved. The caller owns all allocation, synchronization and release decisions.

CPU-readable allocations can have a different GPU memory layout. Compare the complete frame times on the same hardware before enabling this path by default. Check both transparent edges and opaque wallpaper, including low-alpha rounding and pooled buffers larger than the active strip. Host tests cover conversion and layout. They cannot verify a device driver's mapping or the app's render fence.
