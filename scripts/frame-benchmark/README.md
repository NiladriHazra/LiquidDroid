# Gallery frame pacing

## High refresh phones

Install the signed gallery APK, open Settings and choose the effects to measure. For the
full-effects pass turn on refraction, adaptive color and HDR highlights, keep transparency
enabled, set diffusion to 50% and hide Show FPS. Leave the phone unlocked in portrait.

```sh
python3 scripts/frame-benchmark/motion.py --serial "$ANDROID_SERIAL" \
  --output build/phone-review --target-hz 120 --pages Glass Catalog Adaptive --pairs 3
```

The script records the installed APK digest, model and Android version. Each page gets one
warm-up pair, then a forward and reverse 700 ms drag per measured pair. Every interval
overlapping 100–520 ms from the first new presentation counts, including a stall crossing
either edge. The weighted rate is the number of intervals divided by their total duration.
Each JSON contains the raw intervals and before/after refresh periods in nanoseconds.
The requested refresh rate is a comparison budget. It never changes the phone's display
settings. A variable-rate panel can present at a different rate.

## Fixed-size emulator run

Use the signed gallery release or a minified `:gallery:assembleDemo` build on a dedicated, unlocked Android 12 (API 31) or Android 15 (API 35) test device. Use English, default font scale, portrait 720 × 1560 at 300 dpi and a fixed 60 Hz refresh rate. Leave animations enabled. The host needs Python 3.9+, Pillow and Android platform tools.

```sh
python3 -B scripts/frame-benchmark/measure.py --serial "$ANDROID_SERIAL" \
    --output build/frame-review --pairs 3
```

Choose a new or empty output directory each time. Use `--renderer compose` or `--renderer rune` to isolate one path. The script force-stops and restarts the gallery for each path. It checks focus and process identity before input. It leaves device settings, package data and global frame statistics intact.

## What runs

Each path starts on Materials, locates its panes in the accessibility tree and warms up with one unmeasured out-and-back pair. Three measured pairs give six swipes per path. Use more pairs to characterize variation between gestures.

| Renderer | Gesture | SurfaceFlinger layer |
| --- | --- | --- |
| Compose | Scroll between the Regular Large and Regular Small rows, then return | GalleryActivity window |
| Rune | Move the wallpaper under Clear Large, then drag back | GalleryActivity's SurfaceView |

The return scroll travels 84 pixels farther so the list reaches the top even after touch slop. The horizontal drag travels 327 pixels in each direction, centered on the Clear pane. Both paths check the final layout and reject a run when the sampled image differs from its starting state by two or more RGB levels on average after any round trip. The JSON records the region and maximum drift. The sample covers the moving part of the Compose list or the inside of the Rune pane. Adjacent controls can change quality independently of the pane.

Compare the **same path** across APKs under identical conditions. The two gestures exercise different work. Keep device, wallpaper, theme, thermal conditions and emulator host load consistent. Alternate APK order across runs. Emulator numbers describe that setup only.

## Reading the evidence

`summary.json` combines device details, APK SHA-256 and results per renderer. Each swipe JSON includes the exact layer, coordinates, refresh period, unique actual presentation timestamps and selected intervals. The script compares small screen samples in memory after settling to check that input changed the scene. It saves no screenshots.

* The timestamp source is the second column of `dumpsys SurfaceFlinger --latency`. The previous resting presentation must remain in the ring. The script rejects reordered timestamps, changed refresh periods, shortened motion and lost focus.
* The measured window spans 160–760 ms after the first new presentation of each 1,100 ms swipe. This is a proxy for steady motion. It excludes the preceding idle gap, initial contact and release animations. Entire intervals crossing either boundary count so a stall cannot disappear at a cutoff.
* Percentiles pool active intervals only. A late interval lasts at least 1.5 refresh periods. Estimated missed slots sum `max(0, round(interval / period) - 1)` with halves rounded up. The percentage divides missed slots by presented intervals plus missed slots.
* Presentation cadence includes scheduling, rendering and composition. It cannot establish changed pixels in every frame, GPU execution time, input latency or Android FrameTimeline jank classifications. A device without layer timestamps cannot complete this test.

Run the parser and metric tests without a device with `python3 -B -m unittest discover -s scripts/frame-benchmark`.
