# Android preview 0.2.0 verification

[Signed gallery](https://github.com/NiladriHazra/RuneDroid-Liquid-Glass/releases/download/v0.2.0/RuneDroid-Gallery-arm64.apk) · [Installer example](../../../examples/paired) · [Presentation data](comparison.md) · [Test inventory](verification.json)

## What ran on the release APK

The signed, minified arm64 APK has SHA-256 `d98e7bebb4070637ac254557933ca6cfee14e4fbe8404ec27a9e27fc026b0f9d`. Its installed bytes matched on both the Android 15 emulator and the SM-S721B. The final high-refresh phone run was blocked by the lock screen. The phone table below identifies the earlier builds separately.

On the same Android 15 arm64 emulator, the final APK ran first, followed by the archived 0.1.0 APK. Both used 720 × 1560, 300 dpi, 60 Hz, the default font scale and a hidden FPS overlay. Each path had a warm-up pair followed by six measured 1.1-second swipes. The recorder uses SurfaceFlinger presentation timestamps in the 160–760 ms motion window and checks that the picture changes and returns. The two renderers run different workloads.

| APK | Gesture | Intervals | p50 ms | p95 ms | p99 ms | Longest ms | Est. missed refresh slots |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| [0.1.0](emulator/before/summary.json) | Compose scroll | 221 | 16.643 | 17.912 | 18.741 | 31.720 | 1 |
| [0.2.0](emulator/after/summary.json) | Compose scroll | 222 | 16.669 | 17.697 | 18.259 | 18.661 | 0 |
| 0.1.0 | Rune photo drag | 222 | 16.676 | 18.192 | 19.579 | 19.949 | 0 |
| 0.2.0 | Rune photo drag | 222 | 16.638 | 18.950 | 21.147 | 21.188 | 0 |

On a 60 Hz panel, each slot is about 16.67 ms. The estimate rounds an interval to the nearest number of refresh slots. Intervals can exceed 16.67 ms without crossing the 1.5-slot threshold. Compose had one fewer long interval. Rune p95 increased by 0.758 ms. Host scheduling and the small sample limit how much can be inferred from either difference. The [emulator folder](emulator) includes timestamps, gestures, pixel drift and interval values.

## Samsung phone tests during development

An SM-S721B on API 37 used 1080 × 2340 portrait with refraction, adaptive color and HDR highlights enabled, diffusion at 50%, transparency available and the FPS overlay hidden. The target was 120 Hz. The display reported both 60 and 120 Hz during these tests.

| Capture | Materials frames/s | Catalog frames/s | Adaptive frames/s |
| --- | ---: | ---: | ---: |
| [Released 0.1.0](before/device.json) | 13.9 | 18.5 | 118.9 |
| [First candidate](trial-1/device.json) | 80.4 | 78.6 | 119.5 |
| [Repeat, same APK](trial-2/device.json) | 76.9 | 100.3 | 119.5 |
| [Later candidate](after/device.json) | 89.2 | 78.3 | 120.1 |

The [full comparison](comparison.md) uses the released 0.1.0 and the last measured candidate, whose hash starts with `27f28bd9`. Each page had a warm-up pair and four measured 700 ms gestures. The pooled rates use all intervals overlapping 100–520 ms of motion. The 120.1 result reflects a short sampling window. The candidate includes batched adaptive sampling and refraction invalidation changes. Subsequent work expanded control haptics. These numbers do not measure the final build, long sessions, power use, or speed relative to another library.

Some starts included long gaps. The later candidate’s longest catalog interval was **216.662 ms**. A separate [settled run](trial-settled) on the earlier candidate waited for the scrollbar to fade and checked quiet history. It measured 88.4, 100.0 and 118.9 frames/s. Its timing differs, so those figures are excluded from the comparison.

### Refraction and haptics

Each run toggled Refraction eight times. Four runs per build produced the following Android `gfxinfo` totals and completed vendor vibration events. The percentile columns are medians of the four reported run percentiles.

| Candidate | Janky frames | p95 ms | p99 ms | Completed effects |
| --- | ---: | ---: | ---: | ---: |
| [First](trial-refraction.json) | 44 / 1,120 | 31 | 41 | 32 / 32 |
| [Later](after-refraction.json) | 43 / 1,136 | 26.5 | 32 | 32 / 32 |

The effects alternate click and heavy click on this phone. Event counts cannot tell how strong the motor felt. Frame deadlines in this stress test and display timestamps in the swipe test answer different questions.

## Component and migration checks

- 300 JVM tests across six modules, 101 Rust renderer tests and four native readback tests passed. All 74 installer and tooling tests, 22 frame-tool tests and six scene-summary tests passed.
- Android 15 passed 54 instrumentation tests on the debug builds. They cover accepted taps, opt-out, long press, drag cancellation, menu selection, calendar navigation, picker changes, repeated refraction changes, accessibility and state. The signed gallery passed 29 screen checks. An initial test tapped behind the dock on the shorter viewport. The corrected test scrolls the button into view and verifies the sheet.
- The SwiftUI example type-checked against the iOS 27.2 simulator SDK with an iOS 26 minimum. The Android migration adapted 11 Material calls and kept the customized twelfth. The paired run matched four controls, left one calendar for review and then recognized all five with no more edits. All twelve Android-only controls stayed intact during the paired pass.
- Both Android consumers built and passed lint with zero errors. Two warnings on the starter and three on the fixture cover arm64-only packaging, the v26 icon folder and a newer dependency suggestion. The separate gallery lint report has nine warnings and zero errors.
- The test app verified separate Save and Preview callbacks, a disabled action, switch state and a date retained after changing months. The starter completed two trips through the native screen, preserving theme state. The [74-second recording](https://github.com/NiladriHazra/RuneDroid-Liquid-Glass/releases/download/v0.2.0/RuneDroid-Gallery.mp4) contains eight real-time Android emulator captures. It illustrates interactions and cannot measure display speed.
- The [Android 12 limitations](../../performance.md#scope-and-limitations) still apply. No new Android 12 hardware check or full iOS pixel-equivalence claim is made.

## Recompute the numbers

Use Python 3.9+ and Pillow. From the checkout, run the following after placing the downloaded APK in `build/deliverables/`. Omit `--apk` to check just the included data.

```sh
python3 -B scripts/frame-benchmark/check_release.py --apk build/deliverables/RuneDroid-Gallery-arm64.apk
python3 -B scripts/frame-benchmark/compare.py
```

The first command checks the release digest against the emulator capture, recalculates intervals and verifies the phone comparison. The second prints the candidate table. See the [recording procedure](../../../scripts/frame-benchmark/README.md) for device setup and [release checks](../../releasing.md) to repeat the Android builds.
