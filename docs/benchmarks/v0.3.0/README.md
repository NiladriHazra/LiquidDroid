# Dock transitions on Android 17

The median time to present the first frame associated with a dock tap fell from **41.722 ms** on 0.2.0 to **33.354 ms** on cooled 0.3.0. The difference was 8.368 ms, about one refresh period at 120 Hz. The warm run had more long gaps than 0.2.0. These results cannot establish sustained 120 fps or isolate the effect of temperature.

## Results

Each row covers three runs of 15 taps on one Samsung SM-S721B. Times are in milliseconds. Both 0.3.0 rows use the same signed APK. The candidate was an unpublished intermediate build.

| [Per-tap data](dock.json) | First frame median | First frame p95 | Median peak gap per tap | Longest gap | Gaps over 12.5 ms |
| --- | ---: | ---: | ---: | ---: | ---: |
| 0.2.0 · `before` | 41.722 | 50.257 | 25.024 | 116.631 | 176 / 1,752 (10.05%) |
| Candidate · `candidate` | 33.333 | 41.779 | 25.052 | 75.032 | 126 / 1,903 (6.62%) |
| 0.3.0 warm · `warm` | 33.395 | 49.989 | 33.349 | 91.703 | 236 / 1,729 (13.65%) |
| 0.3.0 cooled · `after` | **33.354** | **41.765** | **25.016** | **66.812** | **175 / 1,853 (9.44%)** |

Each run opened with four round trips between Browse and Settings. On the 12 **Browse → Settings** taps per build, the median first frame took 45.82 ms on 0.2.0 and 33.48 ms on cooled 0.3.0.

### Presented frame rate

For each group, divide the total count of presentation intervals by the sum of their durations in seconds. The 400 ms sampling window follows each scheduled input frame. We omit the first frame’s wait, time between taps and any time before that refresh. These rates describe short bursts of dock animation on one device.

| Group | Intervals | Duration (s) | Presented frames/s |
| --- | ---: | ---: | ---: |
| 0.2.0 | 1,752 | 17.377 | 100.8 |
| Candidate | 1,903 | 17.657 | 107.8 |
| 0.3.0 after filming | 1,729 | 17.667 | 97.9 |
| 0.3.0 after cooling | 1,853 | 17.725 | 104.5 |

The candidate is included for reproducibility. It is a different build from the signed release. Both runs of the signed release belong in the comparison.

## Test conditions

- Android 17 (API 37), 1080 × 2340 portrait, 120 Hz comparison target. Android can vary the refresh period.
- Light appearance with Adaptive color, Refraction, HDR highlights, Show FPS and Haptic feedback on. Group search with tabs and Keep tabs expanded were off. Search stayed separate.
- Android reported light thermal pressure after the warm set and status 0 before each cooled run. The earlier builds have no matched thermal readings.

The [analyzer](../../../scripts/frame-benchmark/tab_switch.py) keeps unflagged activity frames and excludes the FPS overlay window. All 180 taps had a nonzero input event ID. First frame measures that frame’s intended vsync to display presentation. It excludes earlier touch latency and does not time the whole animation. The p95 is the 43rd value of 45 in ascending order.

For each tap, the analyzer takes frames whose intended vsync falls in the first 400 ms from that anchor. A gap is the time between consecutive presentations. The last column counts intervals longer than 1.5 nominal periods, including any effect of changing refresh rates. It does not count dropped frames.

## Repeat the test

On a dedicated phone’s owner profile, match the settings above, stop screen recording, open Browse and let it settle. Set `ANDROID_SERIAL` to the test device and verify the four tab centers. These coordinates apply to the tested layout only. Run from the repository root.

```bash
tabs=(745 163 745 163 745 163 745 163 357 553 357 163 553 745 163)
taps=()
for x in "${tabs[@]}"; do
  taps+=(--tap "$x" 2208)
done
python3 -B scripts/frame-benchmark/tab_switch.py --hz 120 \
  --serial "$ANDROID_SERIAL" "${taps[@]}" > run-1.json
```

The x coordinates are Browse 163, Materials 357, Controls 553 and Settings 745. The script checks focus, resets frame statistics before each tap, reads them 850 ms later and pauses 250 ms between captures. Repeat twice with fresh output names. For the cooled set, check for status 0 in `adb -s "$ANDROID_SERIAL" shell dumpsys thermalservice` before each run. Pool the 45 taps before taking medians.

To verify the published aggregates offline, run this from the same directory.

```sh
python3 -B - <<'PY'
import json
import runpy
from pathlib import Path

report = runpy.run_path("scripts/frame-benchmark/tab_switch.py")["report"]
data = json.loads(Path("docs/benchmarks/v0.3.0/dock.json").read_text())
for name, group in data["groups"].items():
    taps = group["taps"]
    assert len(taps) == group["event_anchors"] == 45
    assert report(taps) == group
    p95 = sorted(t["first_present_ms"] for t in taps)[42]
    print(name, group["median_event_frame_ms"], p95, group["max_gap_ms"])
PY
```

| APK | SHA-256 |
| --- | --- |
| 0.2.0 installed | `d98e7bebb4070637ac254557933ca6cfee14e4fbe8404ec27a9e27fc026b0f9d` |
| Candidate | `5e5c122a9723ab33d95efb1527ea380ed72f8c57810cea894161e628aa9fbc08` |
| 0.3.0 signed | `16d4eab62d7484d9c78cb6ee8fec6ba5271fcda16d9aa8d3f76584c16de4cf18` |
