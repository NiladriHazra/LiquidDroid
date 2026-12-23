# Android performance and visual checks

For the standalone module, see the [portable backdrop benchmark](../benchmarks/portable/README.md). It compares scrolling, movement, tint and resizing against a pinned renderer in one APK. It also checks seven visual states, including switching the effect off and back on. Its results are separate from the gallery and native Rune measurements below.

## 0.3.0 dock transitions

On a Samsung SM-S721B running Android 17 at 1080 × 2340 in portrait, the signed gallery’s median first input-linked frame went from **41.722 ms on 0.2.0 to 33.354 ms on cooled 0.3.0**. The 8.368 ms difference is about one refresh period at the 120 Hz target. Each group covered 45 taps with adaptive color, refraction, HDR highlights, haptics and the FPS meter on.

The same signed APK recorded a **33.395 ms** median in the warm set. Gaps above 12.5 ms accounted for **13.65%** of intervals warm, **9.44%** cooled and **10.05%** on 0.2.0. The first frame metric starts at intended vsync and excludes earlier touch latency. The [dock report](benchmarks/v0.3.0/README.md) includes the Browse → Settings results, thermal checks, APK hashes and replay steps. The [per-tap data](benchmarks/v0.3.0/dock.json) separates both release runs from the unpublished candidate.

## 0.2.0 archive

The [0.2.0 test report](benchmarks/v0.2.0/README.md) separates the release APK, earlier phone builds, raw presentation data and the rapid refraction test. It also covers the paired SwiftUI migration and the signed Android gallery.

- The final APK produced 222 measured intervals per renderer on the Android 15 emulator at 60 Hz. Compose p95 was 17.697 ms and Rune p95 was 18.950 ms. Neither run crossed the estimated missed-slot threshold. Compared with the previous APK on the same emulator, Compose p95 fell 0.215 ms and Rune p95 rose 0.758 ms.
- On an SM-S721B, an earlier candidate improved the Materials scroll from 13.9 to 89.2 presented frames/s. The Catalog rose from 18.5 to 78.3 and Adaptive stayed near 120. A 216.662 ms catalog pause remains visible in the data. See the [matched phone comparison](benchmarks/v0.2.0/comparison.md) before drawing conclusions about a specific device.
- Two development builds each logged 32 completed haptic effects across 32 refraction toggles. The final gallery expanded the button and picker coverage after that measurement. Hardware feel depends on the phone, its vibration settings and the interaction.

For API 31, keep the [earlier compatibility findings](#scope-and-limitations) in mind. The gallery and library accept Android 12 devices, and the visual issues seen on that emulator still need a physical-device check.

## 0.1.0 archive

The remaining sections describe the earlier release, including its original recording and test counts.

[Version 0.1.0](https://github.com/NiladriHazra/LiquidDroid/releases/tag/v0.1.0) · [Results and SHA-256](benchmarks/v0.1.0/summary.json) · [Frame intervals](benchmarks/v0.1.0/frame-intervals.csv) · [Touch data](benchmarks/v0.1.0/touch.csv)

The tests used Android 15 and Android 12 arm64 emulators on one Mac, one LiquidDroid device at a time, at 720 × 1560, 300 dpi and 60 Hz. The gallery APK was signed and minified. Android 12 compatibility checks are listed separately below. Other workloads were active on the host. Emulator scheduling affects long frames and touch timing. These results do not establish sustained FPS on physical phones.

## Frame delivery

| Device | Action | Swipes | Intervals | p50 ms | p95 ms | p99 ms | Late | Missed slots |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Android 15 | Compose list scroll | 16 | 558 | 16.675 | 31.39 | 39.17 | 31 | 6.218% |
| Android 15 | Rune photo drag | 16 | 458 | 17.463 | 40.039 | 66.826 | 95 | 21.843% |
| Android 12 | Rune photo drag | 8 | 116 | 33.811 | 113.931 | 337.991 | 84 | 69.474% |

A 60 Hz display gives each frame about 16.67 ms. Half the intervals were at or below p50. Five percent exceeded p95. Late intervals lasted at least one and a half refresh periods. The last column estimates how many refresh slots were missed, accounting for intervals that spanned several periods.

The [frame benchmark](../scripts/frame-benchmark/README.md) reads actual presentation timestamps from SurfaceFlinger. It warms each path, performs matched outward and return swipes and checks the image after each gesture. It measures the 160–760 ms part of a 1.1 second swipe. Scrolling the Compose list and moving the background inside Rune are different tasks. Keep the FPS overlay off for these runs.

The Android 12 Compose sample produced fewer than four usable intervals in a 600 ms window. The benchmark rejected it. The visual check also showed opaque panels. A separate Rune run completed all eight swipes on Android 12. The slowest interval was 1,406 ms, and the median was 33.8 ms. This run showed substantial stutter under host load.

The gallery’s optional **Show FPS** switch counts app frames per half second. It is useful for spotting pauses while interacting. The table uses the compositor’s timestamps and includes the long intervals that a live counter may average away.

## Encoding a Kotlin scene

| Device | Earlier µs | Current µs | CPU ratio | Earlier bytes | Current bytes | Fewer bytes |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Android 15 | 40.505 | 18.29 | 2.215× | 7267.6 | 4829.1 | 33.6% |
| Android 12 | 39.747 | 16.072 | 2.473× | 7263.6 | 4880.9 | 32.8% |

The optimized path encodes a nine-control Kotlin mixer. The [probe](../scripts/scene-benchmark/README.md) compares the [earlier encoder](https://github.com/NiladriHazra/LiquidDroid/commit/41bae3da343f20c67c8a7d63aaddd65bfd468441) with the release after verifying identical output at 257 slider positions. Each emulator ran five trials with six measured blocks in baseline, current, current, baseline order. Each version encoded 123,360 scenes on each emulator. Time is median thread CPU per update. Bytes are ART allocation per update. The ratio divides earlier CPU time by current CPU time.

This measures scene creation in Kotlin. GPU rendering, Android display composition and end-to-end touch latency are outside the timer. The measurements do not support a 100× application speed claim.

Recalculate the encoder table and check the timing summaries. The verifier uses Python 3.9+ and Pillow. Pass `--apk path/to/LiquidDroid-Gallery-arm64.apk` to verify the measured file too.

```sh
python3 scripts/scene-benchmark/summarize.py docs/benchmarks/v0.1.0/api-35/trial-*.csv
python3 scripts/scene-benchmark/summarize.py docs/benchmarks/v0.1.0/api-31/trial-*.csv
python3 scripts/verify-benchmarks.py docs/benchmarks/v0.1.0
```

## Touch and animation

| Control | Renderer | Holds | Median ms | Before release |
| --- | ---: | ---: | ---: | ---: |
| Switch | Rune | 6 | 34.62 | 6 of 6 |
| Segments | Rune | 6 | 30.48 | 6 of 6 |
| Switch | Compose | 6 | 45.18 | 6 of 6 |
| Segments | Compose | 6 | 39.25 | 6 of 6 |

These are synthetic holds from an **earlier development build** in an Android 15 comparison harness. The study used a 36 dp track. The release uses a 32 dp track. A later run under host load failed to deliver the requested hold, so the earlier study is shown separately. Each median measures time from the app receiving finger-down to the first later presentation of its surface. The last column counts holds with a presentation before finger-up. The timestamps can include a queued frame. This is a proxy for responsiveness and excludes the physical touchscreen and display scanout.

| Control | Renderer | Process ms | Main thread ms | p95 interval ms | Callback ms | Changes |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Switch | Compose | 16.298 | 5.2 | 48.917 | 0.736 | 32 |
| Switch | Rune | 9.9 | 7.264 | 58.321 | 25.052 | 32 |
| Slider | Compose | 17.435 | 5.301 | 58.019 | 0.727 | 816 |
| Slider | Rune | 11.379 | 9.538 | 51.332 | 18.295 | 816 |
| Segments | Compose | 16.598 | 4.693 | 51.705 | 0.785 | 32 |
| Segments | Rune | 7.369 | 5.487 | 43.808 | 23.117 | 32 |

The [control replay](benchmarks/v0.1.0/control-replay.csv) compares the pinned Compose control with the Rust implementation of the same interaction. It alternates the order for four runs of 240 frame intervals per control and renderer. Process and main-thread CPU are medians of per-run means. The p95 interval is measured between Choreographer callbacks. The callback column measures time from synthetic dispatch to a state change. Rune commits actions during the frame step, which can delay Kotlin callbacks. These results come from a diagnostic app and are separate from the gallery frame test.

Rune used 35–56% less process CPU per interval in this replay. Its main thread used more CPU on all three controls. It recorded a shorter p95 interval for slider and segment motions and a longer one for the switch. Compose delivered state changes sooner on each control. The callback counts add up to 1,760 changes over 5,760 intervals.

The comparison app used the same native library as the release. Process CPU includes worker threads. CPU time and wall time answer different questions. A long display interval can occur even when CPU time is low. The raw files include the per-trial summaries and individual hold and tap measurements.

## How close is the glass?

| Theme | RGB pixels | Selection px | Mean error | p95 error |
| --- | ---: | ---: | ---: | ---: |
| Auto under load · Day | 84,672 | 84 | 22.995 | 78 |
| Auto under load · Night | 84,672 | 84 | 30.549 | 61 |
| Full · Day | 84,672 | 84 | 14.647 | 77 |
| Full · Night | 84,672 | 84 | 8.028 | 38 |
| Frosted · Day | 84,672 | 84 | 23.039 | 78 |
| Frosted · Night | 84,672 | 84 | 30.631 | 61 |

The wallpaper picker uses one 32 dp track, a 28 dp selection and a 48 dp touch area. The reference used a SwiftUI segmented picker over regular glass on an iOS 27.2 simulator. The Android 15 signed app used the same photo in a 390 × 844 viewport at 3× scale. The comparison aligns vertical centers without stretching either capture. Each 882 × 96 crop includes corners and text. Error is the absolute difference in each RGB channel, from 0 to 255. The fonts, decoders and platform edges differ.

In the native gallery choose **Appearance → Full** to keep refraction on smaller controls. During the automatic run the gallery reported Frosted under load. Compared with that run, Full reduced mean color error by 36% during the day and 74% at night. The typefaces and rim highlights still differ.

### Large surfaces

A separate Android study compared the same four photos in both themes against SwiftUI. Each figure is the mean absolute error per color channel over eight matched images. A smaller value is closer. The analysis omits labels, the outer two points and areas outside the pane. The edge band extends 28 points into the pane.

| Region | Compose reference | Earlier Rune | Updated Rune |
| --- | ---: | ---: | ---: |
| Regular interior | 2.258 | 3.554 | 2.156 |
| Regular edge band | 2.353 | 4.243 | 2.809 |
| Clear interior | 5.240 | 5.775 | 2.245 |
| Clear edge band | 8.962 | 9.271 | 2.998 |

The large pane changes reduced interior error by 39% for Regular and 61% for Clear against earlier Rune. The Compose reference still matched the Regular edge more closely. An earlier separate 36 dp pose study compared six switch, three slider and seven segment poses with the Android reference. Its per-control mean errors are in the summary. The release pose pass missed its timing window under load, so the old scores cannot validate release motion.

The [pixel comparison tool](../scripts/pixel-diff.py) compares same-size images. The live Compose controls use the same pinned source modules as the Android reference. Shared results establish integration fidelity for the tested regions only.

## Scope and limitations

All **90 Rust tests** and **288 JVM tests** passed. Gallery debug lint reported 10 warnings and no errors. On Android 15 an early startup stalled during system load. The completed run passed all **25 instrumentation tests**. The signed release completed **29 gallery screen checks**. A separate starter app made two round trips from Compose to Rune with state preserved. The FPS switch survived relaunch, displayed a live reading during motion and showed idle when drawing stopped.

**Android 12 remains experimental.** The emulator installed the same signed APK, verified by SHA-256. The native photo sample rendered both glass panes. After a slow start, the standalone app also completed two round trips with shared state. Several Compose previews were dark or opaque. The Compose comparison matched at rest and retained the old sampled picture after the background changed. The Android 12 run ended on an input timeout with 3 tests passed, 4 failed and 15 unfinished out of 22 selected. The failures involved a screenshot timeout, two changed-background mismatches and one held-contact assertion. The full gallery walk also timed out in Android UI Automator. The FPS switch worked on Compose and Rune, persisted through relaunch and returned to idle. The Android 12 emulator reported graphics buffer errors. Their cause and the behavior on physical Android 12 devices remain unverified.

The 55-second MP4 joins four video-only emulator captures at their recorded speed. There is a 0.20-second black transition near 7.54 seconds in the source recording. The animated README preview holds the prior frame over that transition. Neither file measures display cadence.

Early tests of the standalone dependency and its own sample were separate. The component suite had 61 passes and 12 failures. Its sample had 125 passes, 20 failures and two skips. Those failures included screenshot thresholds, gesture injection and layout expectations. They remain outside the gallery counts. No real-device thermal, battery, 90 Hz or 120 Hz claim is made.
