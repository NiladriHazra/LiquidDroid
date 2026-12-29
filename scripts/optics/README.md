# Adaptive glass on Android

Run `./scripts/liquiddroid :gallery:assembleDebug` from the repository root. The [component tests](../verify-components.sh) and [Android Studio export](../export-compose.py) use the same configuration. Apps using the exported ZIP need no source scripts, Rust toolchain or NDK.

## What changes during a frame

A pane still draws its live glass every time the backdrop changes. Adaptive color separately samples a 16 × 16 region to choose readable foreground and coating colors. During the existing 30 Hz sampling interval a pending request keeps just the most recent source placement. It never retains the drawing scope.

At the deadline the owner records the probe with its original transform and clip. Up to 16 panes on that owner share a strip of pixels. Each pane still applies its own alpha-weighted sRGB calculation, thresholds, revision and cancellation checks. The owner queues newly due samples during a read, keeping at most one outstanding request per node.

* Android 14 and newer use a small pool of hardware buffers. An Android render request draws into a strip. A worker waits for the producer fence and [maps the strip through Rust](native/README.md) where supported. A bitmap read handles devices without a CPU-readable buffer.
* Android 12 and 13, or a failed hardware request, use a batched Compose snapshot. A failed batch can fall back to individual probes.
* The normal visual pass keeps the live backdrop, refraction, blur and HDR settings. A switch retains its lens mode through the press spring and adopts the new setting at rest. Reduced transparency always takes priority.

The two Gradle init scripts copy the pinned sources into variant build directories. They verify the inputs before transforming them and preserve the license and change notices. [Glass](../optics.gradle) changes probe scheduling and readback. [Controls](colors.gradle) adjusts the opacity track, quick colors, picker projection, switch lens and feedback. The original dependency directory stays clean.

The switch releases its parent capture while its solid thumb is at rest. The standard
slider records the track and endpoint symbols and observes the enclosing backdrop only
while its lens is lifted, including the release spring. The build verifies the pinned
slider's SHA-256 before adapting the lifetime from Glasmio 9017164. See the
[Android checks](../../docs/android-smoothness.md) for the cancellation test and scope.

## Reproduce a comparison

Refraction updates invalidate readers of the glass appearance token. Unrelated app content can skip that update. Idle switches record the last lens mode after composition without subscribing to the state they write. The navigation indicator keeps its shader warmup across toggles while using the same palette.

Use `./gradlew` directly without either init script for an unmodified dependency. Compare the same APK variant and device with identical settings using the [phone measurement guide](../frame-benchmark/README.md). The stock dependency will still contain this project's Kotlin and Rust components. Comparing two LiquidDroid releases measures the entire app.

For GPU diagnostics record Perfetto with the app trace category enabled. Look for `LiquidDroid.probes.async.submit`, `LiquidDroid.probes.async.fenceAndPixels` and `LiquidDroid.probes.map`. The fallback emits `LiquidDroid.probes.single`, `LiquidDroid.probes.batch` and `LiquidDroid.probes.readPixels`. A mapping attempt alone does not establish a successful native read.

Drag a pane across a light/dark boundary in both directions, stop abruptly, then change the wallpaper. Check the settled label and tint. Rapidly toggle refraction and check for lost taps, stale glass and changes to other switches. Use the original settings again before the next timed run.
