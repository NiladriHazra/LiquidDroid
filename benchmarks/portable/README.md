# Portable backdrop benchmark

This opt-in app exercises two rounded glass surfaces over a shared background. It has a separate package name, no account and no network use. It runs on API 31 and later. The normal gallery build and consumer library exclude this app.

## Compare a change on one phone

Use a checkout with [the e49c081 reference](https://github.com/NiladriHazra/LiquidDroid/commit/e49c08116a207fd2f99b20e5d5bff2d86d8a83ae) available in local Git history. The benchmark task reads that exact version of `RuneBackdrop.kt` into the build directory under a separate package. This keeps the compiler, Compose version, Android build, signing identity and input sequence the same for the two renderers. If the working renderer matches the reference, the comparison measures natural variation.

Select an unlocked test phone with no existing `dev.liquiddroid.bench` installation. Keep the app visible and leave the phone untouched during capture. The commands below run from the project root and require Python 3 and ADB on the path.

```sh
./scripts/liquiddroid -PportableBench :portableBench:assembleRelease
mkdir -p .research
adb -s "$SERIAL" install --user 0 benchmarks/portable/build/outputs/apk/release/portableBench-release.apk
benchmarks/portable/capture.sh "$SERIAL" .research/paired.log --compare
adb -s "$SERIAL" uninstall --user 0 dev.liquiddroid.bench
python3 -B benchmarks/portable/paired.py .research/paired.log
```

The comparison alternates which renderer goes first in each of four trials. Each scene warms up for 36 callbacks and measures 120. The extra resize scene shrinks the dock and circular button toward 46 dp. The synthetic lift stands in for keyboard movement. It does not open a keyboard.

Before timing, the app compares the bottom half of the window pixel by pixel during scroll, lift, tint, resize, square-corner blur, opaque fallback and restored transparency. The captures stay in memory. A mismatch, dropped metrics, interrupted run or failed live-color check blocks a clean comparison. The checker prints milliseconds and missed deadlines. Inspect both before keeping a change. Small differences are particularly sensitive to GPU frequency, thermal state and other activity.

### Samsung follow-up

Two experiments on the SM-S721B retained the appearance of the reference. Neither justified changing the shipped renderer.

| Experiment | Median run p95, reference → candidate | Decision |
| --- | --- | --- |
| [Move the padded texture transform to layer properties](results/layer-transform.txt) | Scroll 6.63 → 8.74 ms, resize 8.95 → 10.48 ms | Rejected after five visual comparisons |
| Keep a separate layer on the modifier during resizing | Lift 9.38 → 9.15 ms, resize 10.44 → 10.40 ms, tint 6.67 → 6.83 ms | Rejected after seven visual comparisons. Tint missed five deadlines versus two |

The second experiment matched all 1,263,600 pixels per capture across seven comparisons. The results measure equivalence to the Android reference in those states. They do not establish iOS parity. The first experiment predates the two fallback checks, so its archived log will fail the current seven-check requirement. Both experiments used development versions of the benchmark. Replay the [second timing report](results/reused-layer.txt) and check the validator with the following commands.

```sh
python3 -B benchmarks/portable/paired.py benchmarks/portable/results/reused-layer.txt
python3 -B -m unittest discover -s benchmarks/portable
```

## Single-renderer mode

- The pixel check switches a solid background from red to blue behind the dock. PixelCopy reads a pixel from the center of the long lens. Both samples must favor the expected channel by more than 35 levels.
- Scroll moves synthetic high-contrast rows behind the fixed dock. Lift translates the dock by up to 208 dp over a stationary background. Tint animates the translucent overlay on both panels. Each panel is 62 dp high. These are isolated workloads, with no actual input method, account, list binding or network traffic.
- Each workload warms up for 90 callbacks and requests 240 more. The activity logs Android FrameMetrics on a separate thread, filtered to the interval between the first and last measured callbacks. The last scene can produce fewer frame reports because changing a property does not always submit a new frame. The summary rejects dropped reports.
- `hz` is the Compose callback cadence. It does not measure how many frames the display presented. `total`, `gpu` and `draw` are duration percentiles in milliseconds. `late` counts reports with TOTAL_DURATION above the frame-specific DEADLINE. Compare identical workloads and phone settings. Do not use a fixed 8.33 ms cutoff to reinterpret pipelined Android durations.

## Reproduce on an isolated test device

Start in the LiquidDroid checkout. Run the following for each version, preserving the resulting APKs separately. For the historical tint comparison, use the benchmark and Gradle files from `e49c081` in a scratch checkout with the portable source from `5b81349`, then repeat with the portable source from `e49c081`. The release variant uses a local debug signing key so the APK stays separate from distributed artifacts.

```sh
./scripts/liquiddroid -PportableBench :portableBench:assembleRelease
cp benchmarks/portable/build/outputs/apk/release/portableBench-release.apk "$OUT"
```

Use the same serial and signing key. Set `OUT` before the build. Name the logs by variant and run number. Alternate variants, keep the screen unlocked, avoid touching it during each run, and repeat each variant six times.

```sh
mkdir -p .research/logs
adb -s "$SERIAL" install -r --user 0 "$BASELINE_APK"
benchmarks/portable/capture.sh "$SERIAL" .research/logs/bench-baseline1.log
adb -s "$SERIAL" install -r --user 0 "$TINT_APK"
benchmarks/portable/capture.sh "$SERIAL" .research/logs/bench-tint1.log
python3 -B benchmarks/portable/summarize.py .research/result.csv --logs .research/logs
adb -s "$SERIAL" uninstall --user 0 dev.liquiddroid.bench
```

The summarizer stores one row per workload per run. It reports medians of per-run percentiles and sums frame counts, late frames and missing reports. Run it directly on a saved CSV to recompute a summary.

## Samsung SM-S721B

Android API 37, 1080 × 2340 px, effective density 420 dpi. Both variants use identical Compose geometry, the same 18 dp blur radius, and the same synthetic input. The paired tests ran on a personal phone without locking GPU frequency, temperature or the system refresh rate. Expect run-to-run variation. Results apply to this isolated workload only.

The [first experiment](combined.csv) combined deferred tint reads with an extra translated graphics layer. It reduced late tint reports from 58 to 14 across 1,248 reports per variant. Lift p95 rose from 9.09 to 9.76 ms. We dropped the extra layer. The `move` label in the CSV identifies this discarded experiment.

### Final comparison

For the second comparison we changed only when the overlay color is read. Compose can reuse the same draw cache and optical effects when the tint animates. [Six paired runs](samsung.csv) in baseline/candidate, candidate/baseline, candidate/baseline, candidate/baseline, baseline/candidate and candidate/baseline order gave the results below. Runs interrupted by a focus change were discarded. All included runs passed the live pixel check, with zero dropped FrameMetrics reports.

| Scene | Version | Reports | Total p50 (ms) | Total p95 (ms) | Draw p95 (ms) | Missed deadlines |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| Scroll | 5b81349 | 1436 | 9.352 | 10.075 | 1.680 | 1 |
| Scroll | Deferred tint | 1440 | 7.644 | 9.633 | 1.828 | 4 |
| Lift | 5b81349 | 1440 | 8.117 | 9.661 | 2.606 | 1 |
| Lift | Deferred tint | 1440 | 7.347 | 9.301 | 2.640 | 2 |
| Tint | 5b81349 | 1248 | 7.034 | 9.470 | 2.156 | 56 |
| Tint | Deferred tint | 1246 | 5.718 | 7.388 | 1.358 | 9 |

For tint animations the median run p95 decreased by 22%. The missed deadline rate went from 4.49% to 0.72%. The 1080 × 450 px crop of the settled dock matched the original byte for byte. The callback cadence was around 120 Hz throughout. Scroll and lift showed small differences in both directions, including more deadline misses, so these runs do not establish a general speedup for those workloads. Verify complex app screens separately.
