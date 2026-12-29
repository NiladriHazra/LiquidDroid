# Android scene encoding benchmark

This opt-in probe compares the Kotlin builder in the working tree with a compatible Git revision. It runs the same nine-control mixer on one Android Runtime thread. There is no window, GPU work or gesture dispatch. Results describe the cost of rebuilding a controlled scene.

Use JDK 21, the Android SDK, Python 3 and a checkout with Git history. The default baseline is the revision immediately before the packet writer changed. Pass `--base <commit>` to compare another compatible version.

```sh
python3 scripts/scene-benchmark/measure.py
python3 scripts/scene-benchmark/measure.py --serial "$ANDROID_SERIAL" --skip-build
```

You can also use `--serial` alone to build and run in one step. Set it to the intended Android test device. The probe copies one temporary APK to the selected device, runs the code with Android's `app_process` and removes that file. It doesn't install an app. Only use trusted source revisions.

The build puts each encoder in a separate package under the module's ignored build directory. It first checks byte equality at all 257 slider positions. Each batch builds 2,056 scenes. The order alternates in blocks of four, with the baseline at both ends and the current code in the middle. Six warmup blocks precede six measured blocks.

## Compare on a development machine

With JDK 21 and the Android SDK set up, run the same pair of encoders without a device.

```sh
python3 -B scripts/scene-benchmark/measure.py --host --base 3896a6a
```

The host test compares packets and callback keys at 257 positions. It runs 30 warmup blocks
for the JVM JIT and six measured blocks in the same order as the Android probe. Each run
overwrites `scripts/scene-benchmark/build/host.csv`. The JVM's `ThreadMXBean` reports CPU time
and allocated bytes on the test thread. Keep these results separate from ART, rendering
and display timing. The Android summarizer accepts only the device CSV format.

## What one update measures

The timer surrounds the loop in [SceneBench.kt](src/main/kotlin/SceneBench.kt). Each iteration calculates a slider value, rebuilds the [mixer](Mixer.kt.in) and its encoded packet, then stores the result in a volatile field. `Debug.threadCpuTimeNanos()` measures CPU time on the calling thread. The process-wide ART counter `art.gc.bytes-allocated` measures allocated bytes over the batch and can include other runtime activity. The initial packet comparison, warmup and CSV output are outside the timed loop.

These measurements cover the Kotlin update on this workload. Use the [frame benchmark](../frame-benchmark/README.md) to measure presentation during a gesture. Repeat both on physical devices before drawing conclusions about a phone.

## Combine independent runs

After building once, use the same probe and device for every run in a series. Each invocation overwrites `build/batches.csv`, so save a separate copy before starting the next run.

```sh
set -e
bench=scripts/scene-benchmark
series=$(mktemp -d "$bench/build/trials.XXXXXX")
for trial in 1 2 3 4 5; do
    python3 "$bench/measure.py" --serial "${ANDROID_SERIAL:?Select a device}" --skip-build
    cp "$bench/build/batches.csv" "$series/$trial.csv"
done
python3 "$bench/summarize.py" "$series"/*.csv
```

The summary divides each batch total by 2,056 scenes, takes the median of 12 batches per encoder in each run, then takes the median across runs. The JSON reports each encoder's `cpu` in microseconds per update and `bytes` in ART bytes per update. Each `runs` entry is a pair of those values in input order. `trials` and `scenes` count runs and updates per encoder.

`speedup` divides baseline CPU time by current CPU time. `fewer` is the percentage reduction in allocated bytes from baseline. Both use the displayed medians and return `null` for a zero denominator.

The helper rejects incomplete or reordered blocks, duplicate trials and inconsistent metadata. The standard CSV has no device, API or commit identifiers. Keep different setups in separate series. If you add columns for those details, give each column one constant value across all rows and files. The summary omits paths and metadata.
