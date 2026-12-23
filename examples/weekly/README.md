# LiquidDroid · Weekly view

An independent Rune scene for comparing sleep, steps and resting heart rate across seven days of **synthetic data**. Tap a tab to change metrics, a bar to change the selected day, or the theme button to switch appearance. The horizontal line marks the rounded daily mean. Each chart scales to its own metric and starts at zero.

Rune owns the entire scene. The panel and tabs use Rune’s in-window backdrop blur, translucent colors and rims. This example exercises neither the separate `rune-light` refraction renderer nor an Android Compose overlay. It has no account, permissions or data connections.

## Run the desktop scene

Use Rust 1.99.1, matching [the pinned Rune revision](https://github.com/anomalyco/rune/blob/0d3b016b85bc78ebecd6634d0bed019a9b364b83/rust-toolchain.toml). Run from this directory. The initial Cargo invocation fetches dependencies.

```sh
cargo +1.99.1 test --lib -j 1
cargo +1.99.1 run -j 1 --bin liquiddroid-pulse
```

The tests exercise tab changes, day selection and theme changes using the Rune runtime. To capture deterministic desktop previews without opening a window, run these commands.

```sh
mkdir -p captures
cargo +1.99.1 build -j 1 --bin liquiddroid-pulse
target/debug/liquiddroid-pulse --snap captures/sleep.png --settle --scale 2
target/debug/liquiddroid-pulse --snap captures/sleep-dark.png --settle --scene dark --scale 2
target/debug/liquiddroid-pulse --snap captures/steps.png --settle --scene steps --scale 2
target/debug/liquiddroid-pulse --snap captures/heart.png --settle --scene heart --scale 2
```

## Android host

The Rust library exports Rune’s Android JNI entry point. The manifest selects `dev.rune.RuneActivity` and `libliquiddroid_pulse.so`. The [Rune CLI Android packager](https://github.com/anomalyco/rune/blob/0d3b016b85bc78ebecd6634d0bed019a9b364b83/crates/rune-cli/README.md) resolves its Kotlin host from the same dependency. Use the matching CLI, SDK platform 36, NDK, JDK, Kotlin compiler and Rust 1.99.1 with the Android ARM64 target. The demo sets a minimum SDK of 31.

```sh
RUSTUP_TOOLCHAIN=1.99.1 CARGO_BUILD_JOBS=1 rune android build --abi arm64-v8a
```

Check the actual APK on a phone before drawing conclusions about frame pacing, GPU support, touch targets or TalkBack. Desktop snapshots are not Android captures. See [Rune’s Android host documentation](https://github.com/anomalyco/rune/blob/0d3b016b85bc78ebecd6634d0bed019a9b364b83/ANDROID.md).
